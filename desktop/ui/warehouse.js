import { PRODUCTS, CELL_STOCK, initialTasks, initialJournal } from './demo-data.js';
import { LOCATIONS } from './locations.js';

const DEMO_KEY = 'smart-warehouse-demo-v1';
const SETTINGS_KEY = 'smart-warehouse-connection-v1';

function readStorage(key) {
  try { return JSON.parse(localStorage.getItem(key)); } catch { return null; }
}

function writeStorage(key, value) {
  try { localStorage.setItem(key, JSON.stringify(value)); } catch { /* Keep the current session usable. */ }
}

export function savedConnection() {
  return readStorage(SETTINGS_KEY) ?? { mode: 'demo', url: '' };
}

export async function connect(settings) {
  let url = settings.url;
  if (settings.mode === 'live') {
    url = await invoke('configure_api', { settings: { url, username: settings.username, password: settings.password } });
  } else if (window.__TAURI__) {
    await invoke('configure_api', { settings: null });
  }
  writeStorage(SETTINGS_KEY, { mode: settings.mode, url });
  return { ...settings, url };
}

function invoke(command, args) {
  if (!window.__TAURI__) throw new Error('Для подключения к 1С запустите приложение для Windows.');
  return window.__TAURI__.core.invoke(command, args);
}

const request = (name, data) => invoke('request_api', { request: data ? { [name]: data } : name });
const unavailable = error => [404, 405, 501].includes(error.status);

function list(data, name) {
  if (!Array.isArray(data)) throw new Error(`1С вернула неожиданный формат данных (${name}).`);
  return data;
}

function product(row) {
  return { id: row.itemId, name: row.itemName, unit: row.unit ?? '' };
}

function stockItems(data) {
  return list(data, 'остатки').filter(row => row.quantity > 0)
    .map(row => ({ productId: row.itemId, qty: row.quantity, product: product(row) }));
}

function task(row) {
  return {
    id: String(row.id), type: row.type === 'putaway' ? 'place' : row.type,
    status: row.status === 'completed' ? 'done' : row.status,
    productId: row.itemId, product: product(row), unit: row.unit ?? '',
    qty: row.quantity, factQty: row.actualQuantity,
    fromCell: row.fromCell, toCell: row.toCell, confirmedAt: row.confirmedAt,
  };
}

async function cellStock(address) {
  const data = await request('cellStock', { address });
  if (data.address !== address) throw new Error('1С вернула остатки другой ячейки.');
  return stockItems(data.items);
}

async function liveMap() {
  try {
    const data = list(await request('stock'), 'карта');
    return data.map(cell => ({ ...cell, items: stockItems(cell.items) }));
  } catch (error) {
    if (!unavailable(error)) throw error;
  }

  // Пока нет запроса всей карты, берём адреса склада из поставленного набора.
  const cells = [];
  for (let offset = 0; offset < LOCATIONS.length; offset += 6) {
    const batch = LOCATIONS.slice(offset, offset + 6);
    const loaded = await Promise.all(batch.map(async cell => ({ ...cell, items: await cellStock(cell.address) })));
    cells.push(...loaded);
  }
  return cells;
}

const live = {
  async tasks() { return list(await request('tasks'), 'задания').map(task); },
  map: liveMap,
  cellStock,
  async journal() {
    try { return list(await request('journal'), 'журнал').map(task); }
    catch (error) {
      if (unavailable(error)) throw { ...error, message: 'Журнал пока недоступен. В публикации 1С нужен GET /journal.' };
      throw error;
    }
  },
  async catalogs() {
    const methods = ['products', 'cells'];
    const [products, cells] = await Promise.allSettled(methods.map(name => request(name)));
    const missing = [];
    for (const [index, result] of [products, cells].entries()) {
      if (result.status === 'fulfilled') continue;
      if (!unavailable(result.reason)) throw result.reason;
      missing.push(`GET /${methods[index]} (HTTP ${result.reason.status})`);
    }
    if (missing.length) {
      throw { status: 404, message: `В публикации 1С недоступны методы справочников ${missing.join(' и ')}.` };
    }
    return { products: list(products.value, 'товары').map(product), cells: list(cells.value, 'ячейки') };
  },
  async create(data) {
    const result = await request('createTask', { payload: {
      type: data.type === 'place' ? 'putaway' : data.type, itemId: data.productId,
      fromCell: data.fromCell, toCell: data.toCell, quantity: data.qty,
    } });
    if (typeof result?.id !== 'string' || result.status !== 'open') {
      throw new Error('1С вернула неожиданный ответ. Проверьте список заданий перед повтором.');
    }
    return result.id;
  },
};

const demoData = readStorage(DEMO_KEY) ?? {
  tasks: initialTasks(), journal: initialJournal(),
  cells: Array.from({ length: 40 }, (_, index) => {
    const zone = index < 20 ? 'A' : 'B';
    const aisle = Math.floor(index / 10) % 2 + 1;
    const rack = index % 10 + 1;
    const address = `${zone}-${aisle}-${rack}`;
    return { address, zone, aisle, rack, level: 1, items: CELL_STOCK[address] ?? [] };
  }),
};

const demoCell = address => demoData.cells.find(cell => cell.address === address);
const demoProduct = id => PRODUCTS.find(item => item.id === id);
const demoStock = (address, productId) => demoCell(address)?.items.find(item => item.productId === productId);
const saveDemo = () => writeStorage(DEMO_KEY, demoData);

function checkDemoStock(address, productId, qty) {
  const available = demoStock(address, productId)?.qty ?? 0;
  if (available < qty) {
    const product = demoProduct(productId);
    throw new Error(`В ячейке ${address} доступно ${available} ${product.unit} товара «${product.name}».`);
  }
}

const demo = {
  async tasks() { return demoData.tasks; },
  async map() { return demoData.cells; },
  async cellStock(address) { return demoCell(address).items; },
  async journal() { return demoData.journal; },
  async catalogs() { return { products: PRODUCTS, cells: demoData.cells }; },
  async create(data) {
    if (data.fromCell) checkDemoStock(data.fromCell, data.productId, data.qty);
    const id = Math.max(0, ...demoData.tasks.map(item => Number(item.id))) + 1;
    const unit = demoProduct(data.productId).unit;
    demoData.tasks.unshift({ ...data, id, unit, status: 'open' });
    saveDemo();
    return id;
  },
  confirm(id, factQty) {
    const task = demoData.tasks.find(item => String(item.id) === id);
    if (!task || task.status !== 'open') throw new Error('Это задание уже завершено или отсутствует.');
    if (task.fromCell) {
      checkDemoStock(task.fromCell, task.productId, factQty);
      const source = demoStock(task.fromCell, task.productId);
      source.qty -= factQty;
      if (source.qty === 0) {
        const cell = demoCell(task.fromCell);
        cell.items = cell.items.filter(item => item !== source);
      }
    }
    if (task.toCell) {
      const target = demoStock(task.toCell, task.productId);
      if (target) target.qty += factQty;
      else demoCell(task.toCell).items.push({ productId: task.productId, qty: factQty });
    }
    Object.assign(task, { status: 'done', confirmedAt: new Date(), factQty });
    demoData.journal.unshift({ ...task });
    saveDemo();
  },
};

export const warehouse = mode => mode === 'live' ? live : demo;
