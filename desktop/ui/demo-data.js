export const PRODUCTS = [
  { id: 'P0002', name: 'Рис длиннозёрный', unit: 'уп.' },
  { id: 'P0011', name: 'Сахар-песок', unit: 'кг' },
  { id: 'P0007', name: 'Мука пшеничная', unit: 'уп.' },
  { id: 'P0023', name: 'Масло подсолнечное', unit: 'бут.' },
  { id: 'P0031', name: 'Гречка ядрица', unit: 'кг' },
  { id: 'P0044', name: 'Макароны спагетти', unit: 'уп.' },
  { id: 'P0052', name: 'Соль поваренная', unit: 'кг' },
  { id: 'P0063', name: 'Чай чёрный', unit: 'уп.' },
];

export const CELL_STOCK = {
  'A-1-3': [{ productId: 'P0002', qty: 24 }],
  'A-1-6': [{ productId: 'P0011', qty: 150 }],
  'A-1-8': [{ productId: 'P0007', qty: 40 }],
  'A-1-12': [{ productId: 'P0023', qty: 60 }],
  'A-1-15': [{ productId: 'P0002', qty: 12 }],
  'A-1-19': [{ productId: 'P0031', qty: 80 }],
  'B-1-2': [{ productId: 'P0007', qty: 5 }],
  'B-1-5': [{ productId: 'P0044', qty: 30 }],
  'B-1-8': [{ productId: 'P0052', qty: 200 }],
  'B-1-11': [{ productId: 'P0011', qty: 12 }],
  'B-1-14': [{ productId: 'P0063', qty: 18 }],
  'B-1-17': [{ productId: 'P0031', qty: 45 }],
  'B-1-20': [{ productId: 'P0002', qty: 8 }],
};

export function initialTasks() {
  const now = Date.now();
  return [
    { id: 40, type: 'pick', productId: 'P0011', fromCell: 'B-1-11', toCell: null, qty: 12, unit: 'кг', status: 'open', createdAt: new Date(now - 3600000) },
    { id: 39, type: 'place', productId: 'P0007', fromCell: null, toCell: 'B-1-2', qty: 5, unit: 'уп.', status: 'done', createdAt: new Date(now - 7200000), confirmedAt: new Date(now - 7000000) },
  ];
}

export function initialJournal() {
  const now = Date.now();
  return [
    { id: 39, confirmedAt: new Date(now - 7000000),  type: 'place', productId: 'P0007', fromCell: null,     toCell: 'B-1-2', factQty: 5,  unit: 'уп.' },
    { id: 38, confirmedAt: new Date(now - 9000000),  type: 'move',  productId: 'P0002', fromCell: 'A-1-15', toCell: 'A-1-3',  factQty: 6,  unit: 'уп.' },
    { id: 37, confirmedAt: new Date(now - 12000000), type: 'pick',  productId: 'P0011', fromCell: 'B-1-11', toCell: null,     factQty: 20, unit: 'кг' },
    { id: 36, confirmedAt: new Date(now - 18000000), type: 'move',  productId: 'P0023', fromCell: 'A-1-12', toCell: 'A-1-13', factQty: 10, unit: 'бут.' },
  ];
}

