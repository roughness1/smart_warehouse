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
  async cancel(id) {
    const result = await request('cancelTask', { id });
    if (result?.id !== id || result.status !== 'cancelled') {
      throw new Error('1С вернула неожиданный ответ. Обновите список заданий.');
    }
  },
};

function readDemoData() {
  const saved = readStorage(DEMO_KEY);
  if (!saved || !saved.cells.some(cell => cell.aisle === 2)) return saved;

  // The old demo put racks 11–20 in a second aisle with numbers 1–10.
  const oldAddresses = new Map(LOCATIONS.filter(cell => cell.rack > 10)
    .map(cell => [`${cell.zone}-2-${cell.rack - 10}`, cell]));
  const address = old => oldAddresses.get(old)?.address ?? old;
  for (const cell of saved.cells) Object.assign(cell, oldAddresses.get(cell.address));
  for (const task of [...saved.tasks, ...saved.journal]) {
    task.fromCell = address(task.fromCell);
    task.toCell = address(task.toCell);
  }
  return saved;
}

const demoData = readDemoData() ?? {
  tasks: initialTasks(), journal: initialJournal(),
  cells: LOCATIONS.map(cell => ({ ...cell, items: CELL_STOCK[cell.address] ?? [] })),
};

const demoCell = address => demoData.cells.find(cell => cell.address === address);
const demoProduct = id => PRODUCTS.find(item => item.id === id);
const demoStock = (address, productId) => demoCell(address)?.items.find(item => item.productId === productId);
const saveDemo = () => writeStorage(DEMO_KEY, demoData);
const demoCapacity = 100;

export function reservedStock(tasks, address, productId) {
  return tasks.reduce((sum, task) => task.status === 'open' && task.fromCell === address && task.productId === productId
    ? sum + task.qty : sum, 0);
}

export function destinationAvailability(cell, productId, tasks = []) {
  if (cell.items.some(item => item.qty > 0 && item.productId !== productId)) return { conflict: 'stock' };
  const incoming = tasks.filter(task => task.status === 'open' && task.toCell === cell.address);
  if (incoming.some(task => task.productId !== productId)) return { conflict: 'reservation' };

  const stock = cell.items.reduce((total, item) => total + Math.max(0, Number(item.qty)), 0);
  const reserved = incoming.reduce((total, task) => total + Number(task.qty), 0);
  const capacity = cell.capacityUnits;
  return { quantity: Number.isFinite(capacity) ? Math.max(0, capacity - stock - reserved) : null };
}

export function projectStock(cells, tasks) {
  const projected = cells.map(cell => ({ ...cell, items: cell.items.map(item => ({ ...item })) }));
  const byAddress = new Map(projected.map(cell => [cell.address, cell]));

  for (const task of tasks) {
    if (task.status !== 'open' || !Number.isInteger(task.qty) || task.qty <= 0) continue;
    const source = task.type === 'pick' || task.type === 'move' ? byAddress.get(task.fromCell) : null;
    const destination = task.type === 'place' || task.type === 'move' ? byAddress.get(task.toCell) : null;
    for (const [cell, change] of [[source, -task.qty], [destination, task.qty]]) {
      if (!cell) continue;
      const item = cell.items.find(item => item.productId === task.productId);
      if (item) item.qty += change;
      else cell.items.push({ productId: task.productId, product: task.product, qty: change });
    }
  }

  for (const cell of projected) {
    cell.stockShortage = cell.items.some(item => item.qty < 0);
    cell.items = cell.items.filter(item => item.qty > 0);
  }
  return projected;
}

export async function loadMapForecast(api) {
  // The service exposes tasks and stock separately. Discard a forecast if plans changed between reads.
  const openPlans = async () => (await api.tasks()).filter(task => task.status === 'open');
  const planState = tasks => JSON.stringify(tasks.map(task => JSON.stringify([
    task.id, task.type, task.productId, task.fromCell, task.toCell, task.qty,
  ])).sort());
  const before = await openPlans().then(planState, () => null);
  const cells = await api.map();
  if (before === null) return { cells, forecast: null };

  const after = await openPlans().catch(() => null);
  return { cells, forecast: after && before === planState(after) ? projectStock(cells, after) : null };
}

function checkDemoStock(address, productId, qty, reserved = 0) {
  if (!address) return;
  const available = Math.max(0, (demoStock(address, productId)?.qty ?? 0) - reserved);
  if (available < qty) {
    const product = demoProduct(productId);
    throw new Error(`В ячейке ${address} доступно ${available} ${product.unit} товара «${product.name}».`);
  }
}

function checkDemoDestination(address, productId, qty, tasks) {
  if (!address) return;
  const cell = { capacityUnits: demoCapacity, ...demoCell(address) };
  const { conflict, quantity } = destinationAvailability(cell, productId, tasks);
  if (conflict === 'stock') throw new Error(`В ячейке ${address} есть другой товар.`);
  if (conflict === 'reservation') throw new Error(`Ячейка ${address} зарезервирована для другого товара.`);
  if (quantity !== null && qty > quantity) {
    throw new Error(`В ячейке ${address} доступно для размещения ${quantity} учётных единиц.`);
  }
}

const demo = {
  async tasks() { return demoData.tasks; },
  async map() { return demoData.cells.map(cell => ({ capacityUnits: demoCapacity, ...cell })); },
  async cellStock(address) { return demoCell(address).items; },
  async journal() { return demoData.journal; },
  async catalogs() { return { products: PRODUCTS, cells: demoData.cells }; },
  async create(data) {
    checkDemoStock(data.fromCell, data.productId, data.qty, reservedStock(demoData.tasks, data.fromCell, data.productId));
    checkDemoDestination(data.toCell, data.productId, data.qty, demoData.tasks);
    const id = Math.max(0, ...demoData.tasks.map(item => Number(item.id))) + 1;
    const unit = demoProduct(data.productId).unit;
    demoData.tasks.unshift({ ...data, id, unit, status: 'open' });
    saveDemo();
    return id;
  },
  async cancel(id) {
    const task = demoData.tasks.find(item => String(item.id) === id);
    if (!task || task.status === 'done') throw new Error('Это задание уже завершено или отсутствует.');
    task.status = 'cancelled';
    saveDemo();
  },
  confirm(id, factQty) {
    const task = demoData.tasks.find(item => String(item.id) === id);
    if (!task || task.status !== 'open') throw new Error('Это задание уже завершено или отсутствует.');
    if (factQty > task.qty) throw new Error(`Факт не может превышать план: ${task.qty} ${task.unit}.`);
    checkDemoStock(task.fromCell, task.productId, factQty);
    checkDemoDestination(task.toCell, task.productId, factQty);
    if (task.fromCell) {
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
