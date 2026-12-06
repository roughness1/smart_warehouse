import { PRODUCTS } from './demo-data.js';
import { connect, destinationAvailability, loadMapForecast, reservedStock, savedConnection, warehouse } from './warehouse.js';

const $ = selector => document.querySelector(selector);
const $$ = selector => document.querySelectorAll(selector);
const escape = value => String(value ?? '').replace(/[&<>"']/g, char => ({
  '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;',
})[char]);
const operation = { place: ['Размещение', 'op-place'], pick: ['Отбор', 'op-pick'], move: ['Перемещение', 'op-move'] };
const dateFormat = new Intl.DateTimeFormat('ru-RU', { dateStyle: 'short', timeStyle: 'medium' });
const quantityFormat = new Intl.NumberFormat('ru-RU');
const saved = savedConnection();
const state = {
  mode: saved.mode, screen: 'tasks', connection: 'waiting', onlineSettings: saved,
  screens: makeScreens(), selectedCell: null, cellDetail: null,
  showForecast: false, showHeatmap: false,
  query: '', newTaskId: null, saving: false, confirming: false, catalogs: null, formCells: null, formTasks: [],
};

function makeScreens() {
  return Object.fromEntries(['tasks', 'map', 'journal'].map(name => [name, { data: null, error: '', loading: false }]));
}

const backend = () => warehouse(state.mode);
const map = () => state.screens.map.data ?? [];
const cellAt = address => map().find(cell => cell.address === address);
const productOf = item => item.product ?? PRODUCTS.find(product => product.id === item.productId)
  ?? { id: item.productId, name: item.productId, unit: '' };
const cellOrder = (a, b) => a.zone.localeCompare(b.zone) || a.aisle - b.aisle || a.rack - b.rack || a.level - b.level;
const cellItems = cell => cell?.items ?? [];
const isOccupied = cell => cellItems(cell).length > 0;
const errorText = error => error.message || 'Операцию выполнить не удалось.';
const empty = text => `<div class="card feedback">${escape(text)}</div>`;
const loading = '<div class="card feedback" role="status">Загрузка…</div>';

function dateLabel(value) {
  const date = value ? new Date(value) : null;
  return date && !Number.isNaN(date.getTime()) ? dateFormat.format(date) : '—';
}

function toast(text, type = 'success') {
  $('#toast-text').textContent = text;
  $('#toast').className = `toast show ${type}`;
  clearTimeout(toast.timer);
  toast.timer = setTimeout(() => $('#toast').classList.remove('show'), 2800);
}

function showConnection(status) {
  state.connection = status;
  const button = $('#conn');
  button.classList.toggle('offline', status === 'error');
  button.classList.toggle('waiting', state.mode === 'demo' || status === 'waiting');
  $('.conn-label').textContent = state.mode === 'demo' ? 'Деморежим'
    : { waiting: 'Подключение…', connected: '1С · Онлайн', error: 'Ошибка связи с 1С' }[status];
}

function reportApiError(error) {
  if (state.mode !== 'live') return;
  if (error.status == null || error.status >= 500 || [401, 403].includes(error.status)) showConnection('error');
  else if (state.connection === 'waiting') showConnection('connected');
}

function render(name) {
  const entry = state.screens[name];
  $(`#${name}-error`).classList.toggle('show', Boolean(entry.error));
  $(`#${name}-error-text`).textContent = entry.error;
  $(`#refresh-${name}`).disabled = entry.loading;
  $(`[data-retry="${name}"]`).disabled = entry.loading;
  if (name === 'tasks') renderTasks(entry);
  if (name === 'map') renderMap(entry);
  if (name === 'journal') renderJournal(entry);
}

async function load(name, { notify = false, force = false } = {}) {
  const entry = state.screens[name];
  if (entry.loading && !force) return;
  const request = Symbol(name);
  const current = () => entry === state.screens[name] && entry.request === request;
  Object.assign(entry, { request, loading: true, error: '' });
  if (name === 'map') entry.forecast = null;
  render(name);
  try {
    const api = backend();
    const snapshot = name === 'map' && state.showForecast ? await loadMapForecast(api) : null;
    const data = snapshot ? snapshot.cells : await api[name]();
    if (!current()) return;
    entry.data = data;
    if (name === 'map') {
      entry.forecast = snapshot?.forecast ?? null;
      state.cellDetail = null;
      if (!cellAt(state.selectedCell)) state.selectedCell = null;
    }
    if (state.mode === 'live') showConnection('connected');
    if (notify) toast({ tasks: 'Список заданий обновлён', map: 'Карта обновлена', journal: 'Журнал обновлён' }[name]);
  } catch (error) {
    if (!current()) return;
    entry.error = errorText(error);
    if (entry.data) entry.error += ' Показаны последние загруженные данные.';
    reportApiError(error);
  } finally {
    if (current()) {
      entry.loading = false;
      render(name);
    }
  }
}

function switchScreen(name, refresh = true) {
  state.screen = name;
  $$('.nav-btn').forEach(button => {
    const active = button.dataset.screen === name;
    button.classList.toggle('active', active);
    button.setAttribute('aria-current', active ? 'page' : 'false');
  });
  $$('.screen').forEach(section => section.classList.toggle('active', section.id === `screen-${name}`));
  if (refresh) void load(name);
  else render(name);
}

const addressHtml = address => address ? `<span class="cell-addr">${escape(address)}</span>` : '<span class="cell-addr empty">—</span>';
const quantityHtml = (qty, unit) => `<td class="qty-cell">${escape(qty ?? '—')}<span class="unit">${escape(unit)}</span></td>`;

function taskColumns(record) {
  const [label, className] = Object.hasOwn(operation, record.type) ? operation[record.type] : ['—', ''];
  const product = productOf(record);
  return `<td><span class="op-type ${className}"><span class="op-dot"></span>${label}</span></td>
    <td><span class="product-name">${escape(product.name)}</span><span class="product-code">${escape(product.id)}</span></td>
    <td>${addressHtml(record.fromCell)}</td><td>${addressHtml(record.toCell)}</td>`;
}

function renderTasks(entry) {
  const el = $('#tasks-content');
  const tasks = entry.data;
  if (!tasks) { el.innerHTML = entry.loading ? loading : ''; return; }
  if (!tasks.length) { el.innerHTML = empty('Заданий пока нет.'); return; }
  const demo = state.mode === 'demo';
  const newest = tasks.find(task => task.id === state.newTaskId);
  const ordered = newest ? [newest, ...tasks.filter(task => task !== newest)] : tasks;
  el.innerHTML = `<div class="card table-scroll"><table><thead><tr>
    <th>№</th><th>Операция</th><th>Товар</th><th>Откуда</th><th>Куда</th><th>План</th><th>Статус</th><th></th>
    </tr></thead><tbody>${ordered.map(task => {
      const id = String(task.id);
      const status = task.status === 'open' ? '<span class="badge badge-open">Открыто</span>'
        : task.status === 'done' ? '<span class="badge badge-done">Выполнено</span>'
          : task.status === 'cancelled' ? '<span class="badge badge-cancelled">Отменено</span>' : '—';
      const actions = task.status === 'open' ? `
        ${demo ? `<button class="btn btn-ghost btn-sm" data-task-action="confirm" data-task-id="${escape(id)}">Подтвердить (демо)</button>` : ''}
        <button class="btn btn-ghost btn-sm" data-task-action="cancel" data-task-id="${escape(id)}">Отменить</button>` : '';
      return `<tr class="${task.id === state.newTaskId ? 'new' : ''}"><td title="${escape(id)}">#${escape(id.slice(0, 8))}</td>
        ${taskColumns(task)}${quantityHtml(task.qty, task.unit)}<td>${status}</td>
        <td><div class="task-actions">${actions}</div></td></tr>`;
    }).join('')}</tbody></table></div>`;
}

function renderJournal(entry) {
  const el = $('#journal-content');
  if (!entry.data) { el.innerHTML = entry.loading ? loading : ''; return; }
  const records = [...entry.data].sort((a, b) => new Date(b.confirmedAt) - new Date(a.confirmedAt));
  if (!records.length) { el.innerHTML = empty('Подтверждённых операций пока нет.'); return; }
  el.innerHTML = `<div class="card table-scroll"><table><thead><tr>
    <th>Дата и время</th><th>Операция</th><th>Товар</th><th>Откуда</th><th>Куда</th><th>Факт</th>
    </tr></thead><tbody>${records.map(record => `<tr><td>${dateLabel(record.confirmedAt)}</td>
      ${taskColumns(record)}${quantityHtml(record.factQty, record.unit)}</tr>`).join('')}</tbody></table></div>`;
}

const searchText = value => String(value ?? '').toLocaleLowerCase('ru').replaceAll('ё', 'е').trim();

function matchingItems(cell) {
  return cell.items.filter(item => {
    const product = productOf(item);
    return searchText(product.name).includes(state.query) || searchText(product.id).includes(state.query);
  });
}

function renderSearch(cells) {
  const el = $('#search-results');
  el.innerHTML = '';
  if (!state.query) return;
  const matches = cells.filter(cell => matchingItems(cell).length);
  if (!matches.length) { el.innerHTML = empty('По этому запросу ничего не найдено.'); return; }
  el.innerHTML = matches.map(cell => `<button type="button" class="search-result" data-address="${escape(cell.address)}">
    <span class="sr-addr">${escape(cell.address)}</span><span class="sr-info">${matchingItems(cell).map(item => {
      const product = productOf(item);
      return `<span class="sr-qty">${escape(product.name)} · ${escape(item.qty)} ${escape(product.unit)}</span>`;
    }).join('<br>')}</span></button>`).join('');
}

function cellLoad(cell, items = cell.items) {
  const capacity = Number.isFinite(cell.capacityUnits) && cell.capacityUnits >= 0 ? cell.capacityUnits : null;
  const used = items.reduce((total, item) => total + Number(item.qty), 0);
  const percent = capacity > 0 ? used / capacity * 100 : null;
  const overflow = capacity !== null && used > capacity;
  const band = overflow || percent >= 100 ? 'full' : percent >= 90 ? 'near' : percent >= 70 ? 'high'
    : percent > 0 ? 'normal' : used === 0 ? 'empty' : 'unknown';
  return { capacity, used, percent, overflow, band };
}

const loadPercent = percent => `${quantityFormat.format(Math.floor(percent * 10) / 10)}%`;

function mapCell(cell) {
  const selected = state.selectedCell === cell.address;
  const occupied = cell.items.length > 0;
  const { percent, band, overflow } = cellLoad(cell);
  const loadLabel = percent === null ? 'Загрузка недоступна' : `Загрузка ${loadPercent(percent)}`;
  const label = `${cell.address} · ${occupied ? 'Занята' : 'Свободна'} · ${loadLabel}${overflow ? ' · Превышение вместимости' : ''}`;
  const classes = ['cell', occupied ? 'cell-occupied' : 'cell-free', `load-${band}`];
  if (selected) classes.push('cell-selected');
  if (state.query && matchingItems(cell).length) classes.push('cell-match');
  return `<button type="button" class="${classes.join(' ')}" data-address="${escape(cell.address)}"
    aria-pressed="${selected}" aria-label="${escape(label)}" title="${escape(label)}">${escape(cell.rack)}
    ${percent !== null || overflow ? `<progress class="cell-load" aria-hidden="true" max="100" value="${overflow ? 100 : percent}"></progress>` : ''}</button>`;
}

function renderAisle(cells, aisle) {
  const racks = Map.groupBy(cells, cell => cell.rack);
  const rackNumbers = [...racks.keys()];
  const sections = [];
  for (let offset = 0; offset < rackNumbers.length; offset += 5) {
    const group = rackNumbers.slice(offset, offset + 5);
    sections.push(`<div class="section-group"><div class="section-group-label">Секция ${sections.length + 1}</div>
      ${group.map(rack => `<div class="rack">${racks.get(rack).map(cell => `<div class="rack-level">${mapCell(cell)}</div>`).join('')}</div>`).join('')}</div>`);
  }
  return `<div class="aisle-block"><div class="aisle-label">Проход ${escape(aisle)}</div><div class="sections-container">${sections.join('')}</div></div>`;
}

function renderMap(entry = state.screens.map) {
  const el = $('#zones');
  el.classList.toggle('heatmap', state.showHeatmap);
  const projected = state.showForecast ? entry.forecast : null;
  const forecastStatus = $('#map-forecast-status');
  forecastStatus.textContent = !state.showForecast || projected ? '' : entry.loading ? 'Рассчитываем прогноз…'
    : entry.data ? 'Прогноз недоступен. Показаны фактические данные.' : '';
  forecastStatus.hidden = !forecastStatus.textContent;
  if (!entry.data) { el.innerHTML = entry.loading ? loading : ''; $('#search-results').innerHTML = ''; renderDetail(); return; }
  const focused = document.activeElement?.closest('#zones [data-address], #search-results [data-address]');
  const focusContainer = focused?.closest('#zones, #search-results');
  const cells = [...(projected ?? entry.data)].sort(cellOrder);
  renderSearch(cells);
  el.innerHTML = cells.length ? [...Map.groupBy(cells, cell => cell.zone)].map(([zone, inZone]) => `
    <div class="zone-block"><div class="zone-title">Зона ${escape(zone)}</div>
    ${[...Map.groupBy(inZone, cell => cell.aisle)].map(([aisle, group]) => renderAisle(group, aisle)).join('')}</div>`).join('')
    : empty('Ячеек пока нет.');
  renderDetail(projected?.find(cell => cell.address === state.selectedCell), Boolean(projected));
  if (focusContainer) {
    focusContainer.querySelector(`[data-address="${CSS.escape(focused.dataset.address)}"]`)?.focus({ preventScroll: true });
  }
}

function renderDetail(projectedCell, isForecast = false) {
  const el = $('#cell-detail');
  const actual = cellAt(state.selectedCell);
  const cell = projectedCell ?? actual;
  if (!cell) { el.innerHTML = '<div class="detail-panel"><div class="detail-empty">Выберите ячейку на карте</div></div>'; return; }
  const detail = isForecast ? null : state.cellDetail;
  const items = detail?.items ?? cell.items;
  const status = items.length ? '<span class="badge badge-open">Занята</span>' : '<span class="badge badge-done">Свободна</span>';
  const { capacity, used, percent, overflow } = cellLoad(cell, items);
  const space = capacity !== null
    ? `${quantityFormat.format(Math.max(0, capacity - used))} из ${quantityFormat.format(capacity)} уч. ед.`
    : 'Вместимость недоступна';
  const usage = capacity === null ? `${quantityFormat.format(used)} уч. ед.`
    : `${quantityFormat.format(used)} из ${quantityFormat.format(capacity)}${percent === null ? '' : ` · ${loadPercent(percent)}`}`;
  const content = items.length ? items.map(item => {
    const product = productOf(item);
    return `<div class="detail-item"><div class="detail-item-name">${escape(product.name)} <span class="product-code">${escape(product.id)}</span></div>
      <div class="detail-item-meta">Остаток: <strong>${escape(item.qty)} ${escape(product.unit)}</strong></div></div>`;
  }).join('') : '<div class="detail-empty-cell">Ячейка пуста</div>';
  el.innerHTML = `<div class="detail-panel"><div class="detail-header">
    <div class="detail-cell-addr">${escape(cell.address)}</div>
    <div class="detail-cell-meta">Зона ${escape(cell.zone)} · Проход ${escape(cell.aisle)} · Стеллаж ${escape(cell.rack)} · Уровень ${escape(cell.level)}</div>
    ${status}<div class="detail-capacity"><span>${isForecast ? 'Занято по прогнозу' : 'Занято'}</span><strong>${usage}</strong></div>
    <div class="detail-capacity"><span>Свободное место</span><strong>${space}</strong></div>
    ${isForecast ? `<div class="detail-load-note">Фактически занято: ${quantityFormat.format(cellLoad(actual).used)} уч. ед.</div>` : ''}
    ${overflow ? '<div class="form-error show" role="alert">Превышение вместимости</div>' : ''}
    ${cell.stockShortage ? '<div class="form-error show" role="alert">План расхода превышает остаток товара.</div>' : ''}
    </div><div class="detail-section-title">${isForecast ? 'Ожидаемое содержимое' : 'Содержимое'}</div>
    ${detail?.loading ? '<div role="status">Обновляем остатки…</div>' : ''}
    ${detail?.error ? `<div class="form-error show" role="alert">${escape(detail.error)} Показаны данные карты.</div>` : ''}
    ${content}<button class="btn btn-primary" id="detail-create-task">Создать задание из ячейки</button></div>`;
}

async function selectCell(address) {
  state.selectedCell = address;
  const fetchDetails = state.mode === 'live' && !state.showForecast;
  const detail = { loading: fetchDetails };
  state.cellDetail = detail;
  renderMap();
  $(`#zones [data-address="${CSS.escape(address)}"]`)?.scrollIntoView({ block: 'nearest', inline: 'nearest' });
  if (!fetchDetails) return;
  try {
    const items = await backend().cellStock(address);
    if (state.cellDetail !== detail) return;
    cellAt(address).items = items;
    detail.items = items;
    showConnection('connected');
  } catch (error) {
    if (state.cellDetail !== detail) return;
    detail.error = errorText(error);
    reportApiError(error);
  } finally {
    if (state.cellDetail === detail) { detail.loading = false; renderMap(); }
  }
}

function dialogError(id, text = '') {
  const el = $(`#${id}-error`);
  el.classList.toggle('show', Boolean(text));
  el.textContent = text;
}

function showDialog(id, focusSelector) {
  const dialog = $(`#${id}`);
  dialog.opener = document.activeElement;
  dialog.classList.add('show');
  $('#app').inert = true;
  if (focusSelector) $(focusSelector).focus();
}

function closeDialog(id) {
  const dialog = $(`#${id}`);
  if (!dialog.classList.contains('show')) return;
  dialog.classList.remove('show');
  $('#app').inert = false;
  dialog.opener?.focus();
}

const typeValue = () => $('input[name="op"]:checked')?.value;
const productValue = () => state.catalogs?.products.find(item => item.id === $('#f-product').value);
const option = (value, label) => `<option value="${escape(value)}">${escape(label)}</option>`;
const placeholderOption = text => `<option value="" disabled selected>${escape(text)}</option>`;

const formCell = address => state.formCells?.find(cell => cell.address === address);
const availableStock = (address, item) => Math.max(0, item.qty - reservedStock(state.formTasks, address, item.productId));
const cellProducts = cell => cellItems(cell).filter(item => availableStock(cell.address, item) > 0).map(productOf);

function setNote(text = '') {
  const note = $('#form-note');
  note.textContent = text;
  note.classList.toggle('show', Boolean(text));
}

function validateQty() {
  const input = $('#f-qty');
  const error = $('#f-qty-error');
  const raw = input.value.trim();
  const max = input.max ? Number(input.max) : null;
  const qty = positiveInteger(raw);
  let text = '';
  if (raw && qty === null) {
    text = 'Введите целое число больше нуля.';
  } else if (raw && max !== null && qty > max) {
    text = `Допустимое количество — до ${max} ${$('#f-unit').textContent}.`;
  }
  error.textContent = text;
  error.classList.toggle('show', Boolean(text));
  input.classList.toggle('invalid', Boolean(text));
  input.setAttribute('aria-invalid', String(Boolean(text)));
  return !text;
}

function syncForm({ changed = '' } = {}) {
  if (!state.catalogs || !state.formCells) return;
  const type = typeValue();
  const fromSelect = $('#f-from');
  const toSelect = $('#f-to');
  const productSelect = $('#f-product');
  const cells = state.formCells;
  const occupied = cells.filter(cell => cellProducts(cell).length).sort(cellOrder);
  const previous = { from: fromSelect.value, to: toSelect.value, product: productSelect.value };
  const noType = 'Сначала выберите вид операции';
  if (changed) setNote();

  $('#f-from-field').hidden = type === 'place';
  $('#f-to-field').hidden = type === 'pick';
  $('#f-from-hint').textContent = type ? 'Ячейки с доступным остатком.' : noType;
  $('#f-to-hint').textContent = type ? 'Пустые ячейки и ячейки с этим товаром. Место указано с учётом резервов.' : noType;

  const fromEnabled = type === 'move' || type === 'pick';
  const fromChoices = fromEnabled ? occupied : [];
  fromSelect.innerHTML = placeholderOption(!type ? noType
    : fromEnabled ? (fromChoices.length ? '— выберите ячейку —' : 'Нет ячеек с доступным остатком')
      : 'Не требуется для «Размещения»')
    + fromChoices.map(cell => option(cell.address, cell.address)).join('');
  fromSelect.disabled = !fromEnabled || !fromChoices.length;
  fromSelect.value = fromChoices.some(cell => cell.address === previous.from) ? previous.from : '';

  const fromAddress = fromSelect.value;
  let products = [];
  let productPrompt;
  if (!type) {
    productPrompt = noType;
  } else if (type === 'place') {
    products = [...state.catalogs.products].sort((a, b) => a.name.localeCompare(b.name, 'ru'));
    productPrompt = '— выберите товар —';
  } else if (!fromAddress) {
    productPrompt = '— сначала выберите ячейку отправления —';
  } else {
    const stockProductIds = new Set(cellProducts(formCell(fromAddress)).map(product => product.id));
    products = state.catalogs.products.filter(product => stockProductIds.has(product.id))
      .sort((a, b) => a.name.localeCompare(b.name, 'ru'));
    productPrompt = products.length ? '— выберите товар —' : 'В ячейке нет доступных товаров';
  }
  productSelect.innerHTML = placeholderOption(productPrompt)
    + products.map(item => option(item.id, `${item.name} (${item.id})`)).join('');
  productSelect.disabled = !products.length;
  productSelect.value = products.some(item => item.id === previous.product) ? previous.product : '';
  if (changed === 'from' && previous.product && !productSelect.value && fromAddress) {
    const dropped = state.catalogs.products.find(item => item.id === previous.product);
    setNote(`Товар «${dropped?.name ?? previous.product}» недоступен в ячейке ${fromAddress}. Выберите товар заново.`);
  }

  const product = productValue() ?? null;
  const toEnabled = type === 'move' || type === 'place';
  const toChoices = toEnabled && product ? cells.filter(cell => cell.address !== fromAddress).sort(cellOrder)
    .map(cell => ({ cell, ...destinationAvailability(cell, product.id, state.formTasks) }))
    .filter(({ conflict, quantity }) => !conflict && (quantity === null || quantity > 0)) : [];
  toSelect.innerHTML = placeholderOption(!type ? noType : !product ? 'Сначала выберите товар'
    : toChoices.length ? '— выберите ячейку —' : 'Нет подходящих ячеек')
    + toChoices.map(({ cell, quantity }) => option(cell.address, [cell.address,
      isOccupied(cell) ? 'пополнение' : '', quantity === null ? '' : `${quantity} ${product.unit}`,
    ].filter(Boolean).join(' · '))).join('');
  toSelect.disabled = !toChoices.length;
  toSelect.value = toChoices.some(({ cell }) => cell.address === previous.to) ? previous.to : '';

  const sourceItem = cellItems(formCell(fromAddress)).find(item => item.productId === product?.id);
  const sourceLimit = sourceItem ? availableStock(fromAddress, sourceItem) : null;
  const destination = toChoices.find(({ cell }) => cell.address === toSelect.value);
  const targetLimit = destination?.quantity ?? null;
  const maxQty = sourceLimit === null ? targetLimit : targetLimit === null ? sourceLimit : Math.min(sourceLimit, targetLimit);
  const qty = $('#f-qty');
  qty.disabled = !product || (toEnabled && !destination);
  if (!product) qty.value = '';
  if (maxQty === null) qty.removeAttribute('max'); else qty.max = String(maxQty);
  qty.placeholder = product
    ? (!destination && toEnabled ? 'Сначала выберите ячейку назначения'
      : maxQty === null ? 'Целое положительное число' : `Не больше ${maxQty}`)
    : 'Сначала выберите товар';
  $('#f-unit').textContent = product?.unit || '—';
  const hint = $('#f-qty-hint');
  hint.hidden = maxQty === null;
  hint.textContent = [
    sourceLimit === null ? '' : `Доступно в ${fromAddress}: ${sourceLimit} ${product.unit}`,
    targetLimit === null ? '' : `Место в ${destination.cell.address} с учётом резервов: ${targetLimit} ${product.unit}`,
  ].filter(Boolean).join(' · ');
  validateQty();
}

function prefillFromCell(address) {
  const cell = state.formCells?.find(item => item.address === address);
  if (!cell) return;
  const type = isOccupied(cell) ? 'move' : 'place';
  const radio = $(`input[name="op"][value="${type}"]`);
  if (!radio) return;
  radio.checked = true;
  syncForm();
  if (type === 'move') {
    $('#f-from').value = address;
    syncForm();
    const items = cellItems(cell);
    if (items.length === 1) {
      $('#f-product').value = items[0].productId;
      syncForm();
    }
  } else {
    // The destination is applied once a product is selected.
    $('#modal').preferredDestination = address;
  }
}

async function openTask(address) {
  if (state.saving) return;
  const form = $('#modal');
  state.catalogs = null;
  state.formCells = null;
  state.formTasks = [];
  form.preferredDestination = null;
  $('#f-from-field').hidden = $('#f-to-field').hidden = false;
  dialogError('form');
  setNote();
  $('#fill-example').hidden = state.mode !== 'demo';
  $('#fill-example').disabled = true;
  $$('input[name="op"]').forEach(radio => { radio.checked = false; });
  $('#f-qty').value = '';
  $('#f-qty').removeAttribute('max');
  $('#f-qty').disabled = true;
  $('#f-qty-error').classList.remove('show');
  $('#f-qty-error').textContent = '';
  $('#f-qty-hint').hidden = true;
  $('#f-unit').textContent = '—';
  $('#f-product').innerHTML = placeholderOption('Загрузка справочника…');
  $('#f-from').innerHTML = placeholderOption('Загрузка адресов…');
  $('#f-to').innerHTML = placeholderOption('Загрузка адресов…');
  $('#f-product').disabled = $('#f-from').disabled = $('#f-to').disabled = true;
  $('#modal-save').disabled = true;
  showDialog('modal', '#modal-close');
  const request = Symbol('catalogs');
  form.catalogRequest = request;
  try {
    const [catalogs, cells, tasks] = await Promise.all([backend().catalogs(), backend().map(), backend().tasks()]);
    if (form.catalogRequest !== request) return;
    state.catalogs = catalogs;
    state.formCells = cells;
    state.formTasks = tasks;
    if (state.mode === 'live') showConnection('connected');
    $('#fill-example').disabled = false;
    $('#modal-save').disabled = false;
    syncForm();
    if (address) prefillFromCell(address);
  } catch (error) {
    if (form.catalogRequest !== request) return;
    reportApiError(error);
    $('#f-product').innerHTML = $('#f-from').innerHTML = $('#f-to').innerHTML = placeholderOption('Справочник недоступен');
    dialogError('form', errorText(error));
  }
}

function closeTask() {
  if (state.saving) return;
  $('#modal').catalogRequest = null;
  closeDialog('modal');
}

function fillExample() {
  if (!state.formCells) return;
  setNote();
  dialogError('form');
  $('input[name="op"][value="move"]').checked = true;
  $('#f-qty').value = '';
  syncForm();
  $('#f-from').value = 'A-1-3';
  syncForm();
  $('#f-product').value = 'P0002';
  syncForm();
  $('#f-to').value = 'A-1-4';
  syncForm();
  $('#f-qty').value = '1';
  validateQty();
}

function positiveInteger(raw) {
  const value = Number(raw);
  return /^\d+$/.test(raw) && Number.isSafeInteger(value) && value > 0 ? value : null;
}

async function saveTask() {
  if (state.saving || !state.catalogs) return;
  const type = typeValue();
  const product = productValue();
  const fromCell = type === 'place' ? null : $('#f-from').value || null;
  const toCell = type === 'pick' ? null : $('#f-to').value || null;
  const qty = positiveInteger($('#f-qty').value);
  let error = '';
  if (!type) error = 'Выберите вид операции.';
  else if (!product) error = 'Выберите товар.';
  else if (type !== 'place' && !fromCell) error = 'Выберите ячейку отправления.';
  else if (type !== 'pick' && !toCell) error = 'Выберите ячейку назначения.';
  else if (fromCell && fromCell === toCell) error = 'Ячейки отправления и назначения должны различаться.';
  else if (!qty) error = 'Количество должно быть положительным целым числом.';
  dialogError('form', error);
  if (error) return;
  if (!validateQty()) { $('#f-qty').focus(); return; }
  state.saving = true;
  const formBody = $('#modal .modal-body');
  formBody.inert = true;
  $('#modal-save').disabled = $('#modal-close').disabled = $('#modal-cancel').disabled = true;
  $('#modal-save').textContent = 'Сохраняем…';
  try {
    state.newTaskId = await backend().create({ type, productId: product.id, fromCell, toCell, qty });
  } catch (error) {
    dialogError('form', errorText(error));
    reportApiError(error);
    return;
  } finally {
    state.saving = false;
    formBody.inert = false;
    $('#modal-save').disabled = $('#modal-close').disabled = $('#modal-cancel').disabled = false;
    $('#modal-save').textContent = 'Сохранить';
  }
  closeTask();
  switchScreen('tasks', false);
  $('#screen-tasks').scrollTop = 0;
  toast('Задание создано');
  const newTaskId = state.newTaskId;
  await load('tasks', { force: true });
  setTimeout(() => {
    if (state.newTaskId === newTaskId) state.newTaskId = null;
  }, 2000);
}

function openConfirmation(id, action) {
  const cancelling = action === 'cancel';
  if (!cancelling && state.mode !== 'demo') return;
  const task = state.screens.tasks.data?.find(item => String(item.id) === id);
  if (!task || task.status !== 'open') return;
  const form = $('#confirmation-form');
  form.dataset.task = id;
  form.dataset.action = action;
  $('#confirmation-title').textContent = cancelling ? 'Отменить задание?' : 'Подтверждение Android · демо';
  $('#confirmation-summary').textContent = `#${id.slice(0, 8)} · ${productOf(task).name} · ${task.fromCell ?? '—'} → ${task.toCell ?? '—'}`;
  $('#confirmation-quantity-field').hidden = cancelling;
  $('#confirmation-quantity').disabled = cancelling;
  $('#confirmation-quantity').value = task.qty;
  $('#confirmation-unit').textContent = task.unit;
  $('#confirmation-submit').textContent = cancelling ? 'Отменить задание' : 'Подтвердить';
  dialogError('confirmation');
  showDialog('confirmation-modal', cancelling ? '#confirmation-close' : '#confirmation-quantity');
}

function closeConfirmation() {
  if (!state.confirming) closeDialog('confirmation-modal');
}

async function submitConfirmation(event) {
  event.preventDefault();
  if (state.confirming) return;
  const { task: id, action } = event.currentTarget.dataset;
  const cancelling = action === 'cancel';
  if (!cancelling && state.mode !== 'demo') return;
  const quantity = positiveInteger($('#confirmation-quantity').value);
  if (!cancelling && !quantity) { dialogError('confirmation', 'Введите положительное целое количество.'); return; }
  state.confirming = true;
  $('#confirmation-submit').disabled = $('#confirmation-close').disabled = true;
  try {
    if (cancelling) await backend().cancel(id);
    else backend().confirm(id, quantity);
  } catch (error) {
    dialogError('confirmation', errorText(error));
    reportApiError(error);
    if (error.code === 'already_completed') void load('tasks', { force: true });
    return;
  } finally {
    state.confirming = false;
    $('#confirmation-submit').disabled = $('#confirmation-close').disabled = false;
  }
  closeConfirmation();
  toast(cancelling ? 'Задание отменено' : 'Демозадание подтверждено. Остатки обновлены.');
  void load('tasks', { force: true });
}

function openConnection() {
  $('#connection-mode').value = state.mode;
  $('#connection-url').value = state.onlineSettings.url || '';
  $('#connection-user').value = state.onlineSettings.username || '';
  $('#connection-password').value = state.onlineSettings.password || '';
  toggleConnectionFields();
  dialogError('connection');
  showDialog('connection-modal', '#connection-mode');
}

function toggleConnectionFields() {
  const fields = $('#connection-fields');
  fields.hidden = $('#connection-mode').value === 'demo';
  fields.querySelectorAll('input').forEach(input => { input.disabled = fields.hidden; });
  $('#connection-url').required = !fields.hidden;
}

async function saveConnection(event) {
  event.preventDefault();
  const settings = {
    mode: $('#connection-mode').value, url: $('#connection-url').value.trim(),
    username: $('#connection-user').value.trim(), password: $('#connection-password').value,
  };
  const save = $('#connection-save');
  save.disabled = true;
  try { state.onlineSettings = await connect(settings); }
  catch (error) { dialogError('connection', errorText(error)); return; }
  finally { save.disabled = false; }
  state.mode = settings.mode;
  state.screens = makeScreens();
  state.selectedCell = state.cellDetail = state.newTaskId = null;
  showConnection('waiting');
  closeDialog('connection-modal');
  switchScreen(state.screen);
}

async function init() {
  $$('.nav-btn').forEach(button => button.addEventListener('click', () => switchScreen(button.dataset.screen)));
  $$('[data-retry]').forEach(button => button.addEventListener('click', () => void load(button.dataset.retry)));
  for (const name of Object.keys(state.screens)) {
    $(`#refresh-${name}`).addEventListener('click', () => void load(name, { notify: true }));
  }
  $('#tasks-content').addEventListener('click', event => {
    const button = event.target.closest('[data-task-action]');
    if (button) openConfirmation(button.dataset.taskId, button.dataset.taskAction);
  });
  for (const selector of ['#zones', '#search-results']) {
    $(selector).addEventListener('click', event => {
      const button = event.target.closest('[data-address]');
      if (button) void selectCell(button.dataset.address);
    });
  }
  $('#map-search').addEventListener('input', event => {
    state.query = searchText(event.target.value);
    renderMap();
  });
  $$('[data-map-forecast]').forEach(button => button.addEventListener('click', () => {
    const showForecast = button.dataset.mapForecast === 'true';
    if (showForecast === state.showForecast) return;
    state.showForecast = showForecast;
    state.cellDetail = null;
    $$('[data-map-forecast]').forEach(option => option.setAttribute('aria-pressed', option === button));
    void load('map', { force: true });
  }));
  $('#map-heatmap').addEventListener('click', event => {
    state.showHeatmap = !state.showHeatmap;
    event.currentTarget.setAttribute('aria-pressed', state.showHeatmap);
    renderMap();
  });
  $('#create-task').addEventListener('click', () => void openTask());
  $('#cell-detail').addEventListener('click', event => {
    if (event.target.closest('#detail-create-task')) void openTask(state.selectedCell);
  });
  $('#modal-save').addEventListener('click', saveTask);
  $('#fill-example').addEventListener('click', fillExample);
  $('#modal-close').addEventListener('click', closeTask);
  $('#modal-cancel').addEventListener('click', closeTask);
  $$('input[name="op"]').forEach(input => input.addEventListener('change', () => {
    $('#f-qty').value = '';
    setNote();
    dialogError('form');
    syncForm();
  }));
  $('#f-from').addEventListener('change', () => {
    syncForm({ changed: 'from' });
  });
  $('#f-to').addEventListener('change', () => syncForm({ changed: 'to' }));
  $('#f-product').addEventListener('change', () => {
    $('#f-qty').value = '';
    syncForm({ changed: 'product' });
    const preferred = $('#modal').preferredDestination;
    $('#modal').preferredDestination = null;
    if (preferred && [...$('#f-to').options].some(item => item.value === preferred)) {
      $('#f-to').value = preferred;
      syncForm();
    }
  });
  $('#f-qty').addEventListener('input', validateQty);
  $('#f-qty').addEventListener('keydown', event => { if (event.key === 'Enter') void saveTask(); });
  $('#confirmation-form').addEventListener('submit', submitConfirmation);
  $('#confirmation-close').addEventListener('click', closeConfirmation);
  $('#conn').addEventListener('click', openConnection);
  $('#connection-form').addEventListener('submit', saveConnection);
  $('#connection-mode').addEventListener('change', toggleConnectionFields);
  $('#connection-close').addEventListener('click', () => closeDialog('connection-modal'));
  document.addEventListener('keydown', event => {
    if (event.key !== 'Escape') return;
    closeTask();
    closeDialog('connection-modal');
    closeConfirmation();
  });
  showConnection('waiting');
  if (state.mode === 'live') {
    try { state.onlineSettings = await connect({ ...saved, username: '', password: '' }); }
    catch (error) { reportApiError(error); }
  }
  switchScreen('tasks');
}

void init();
