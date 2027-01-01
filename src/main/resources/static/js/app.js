/* WMS 공통 유틸리티 */

const STATUS_LABELS = {
  ORDER_CREATED: '주문 생성', ORDER_HOLD: '주문 보류', READY_TO_SHIP: '출고 준비',
  INBOUND_PENDING: '입고 대기', INBOUND_HOLD: '입고 보류', INBOUND_COMPLETED: '입고 완료',
  OUTBOUND_PENDING: '출고 대기', OUTBOUND_HOLD: '출고 보류', OUTBOUND_COMPLETED: '출고 완료',
  SHIPPED: '출하 완료',
};

function showToast(text, type = 'success') {
  if (!text) return;
  let c = document.getElementById('toast-container');
  if (!c) { c = document.createElement('div'); c.id = 'toast-container'; c.className = 'alert-container'; document.body.appendChild(c); }
  const el = document.createElement('div');
  el.className = `alert alert-${type} toast-message`;
  el.textContent = text;
  c.appendChild(el);
  setTimeout(() => el.remove(), 3500);
}

async function apiFetch(method, path, data) {
  const isForm = data instanceof FormData;
  const opts = { method, headers: isForm ? {} : { 'Content-Type': 'application/json' }, credentials: 'same-origin' };
  if (data != null) opts.body = isForm ? data : JSON.stringify(data);
  const res = await fetch('/api' + path, opts);
  if (res.status === 401) { window.location.href = '/login'; return null; }
  if (res.status === 204) return null;
  const text = await res.text();
  let json = null;
  try { json = text ? JSON.parse(text) : null; } catch { /* 서버가 JSON이 아닌 오류 화면을 준 경우 */ }
  if (!res.ok) throw new Error((json && (json.message || json.error)) || '오류가 발생했습니다.');
  return json;
}

function renderPagination(el, pageData, onPage, onSize) {
  if (!el || !pageData) return;
  const { totalElements = 0, totalPages = 0, number = 0, size = 20 } = pageData;

  const start = totalElements === 0 ? 0 : number * size + 1;
  const end   = Math.min((number + 1) * size, totalElements);
  const infoText = totalElements === 0
    ? '데이터가 없습니다'
    : `총 ${totalElements.toLocaleString()}건 중 ${start}-${end}건`;

  // 페이지 버튼: 현재 페이지 기준 앞뒤 2개씩 + 처음/끝
  const WINDOW = 2;
  let btns = '';
  btns += `<button class="page-btn" data-page="0" ${number === 0 ? 'disabled' : ''}>&laquo;</button>`;
  btns += `<button class="page-btn" data-page="${number - 1}" ${number === 0 ? 'disabled' : ''}>&lsaquo;</button>`;
  if (totalPages > 0) {
    const lo = Math.max(0, number - WINDOW);
    const hi = Math.min(totalPages - 1, number + WINDOW);
    if (lo > 0) btns += `<button class="page-btn" data-page="0">1</button>${lo > 1 ? '<span style="padding:0 4px;color:var(--text-muted)">…</span>' : ''}`;
    for (let i = lo; i <= hi; i++)
      btns += `<button class="page-btn${i === number ? ' active' : ''}" data-page="${i}">${i + 1}</button>`;
    if (hi < totalPages - 1) btns += `${hi < totalPages - 2 ? '<span style="padding:0 4px;color:var(--text-muted)">…</span>' : ''}<button class="page-btn" data-page="${totalPages - 1}">${totalPages}</button>`;
  }
  btns += `<button class="page-btn" data-page="${number + 1}" ${number >= totalPages - 1 ? 'disabled' : ''}>&rsaquo;</button>`;
  btns += `<button class="page-btn" data-page="${totalPages - 1}" ${number >= totalPages - 1 ? 'disabled' : ''}>&raquo;</button>`;

  const sizeOptions = [20, 50, 100].map(v =>
    `<option value="${v}" ${v === size ? 'selected' : ''}>${v}개씩</option>`).join('');

  el.innerHTML = `
    <div class="pagination-wrap">
      <span class="page-info">${infoText}</span>
      <div class="page-buttons">${btns}</div>
      <div class="page-size-wrap">
        <select class="page-size-select" id="page-size-select">${sizeOptions}</select>
      </div>
    </div>`;

  el.querySelectorAll('[data-page]').forEach(b => {
    if (!b.disabled) b.addEventListener('click', () => onPage(+b.dataset.page));
  });
  const sizeEl = el.querySelector('#page-size-select');
  if (sizeEl && onSize) sizeEl.addEventListener('change', () => onSize(+sizeEl.value));
}

const STATUS_BADGE_CLASS = {
  ORDER_CREATED:       'badge-created',
  READY_TO_SHIP:       'badge-created',
  INBOUND_PENDING:     'badge-pending',
  OUTBOUND_PENDING:    'badge-pending',
  ORDER_HOLD:          'badge-hold',
  INBOUND_HOLD:        'badge-hold',
  OUTBOUND_HOLD:       'badge-hold',
  INBOUND_COMPLETED:   'badge-done',
  OUTBOUND_COMPLETED:  'badge-done',
  SHIPPED:             'badge-shipped',
};

function statusBadge(status) {
  const label = STATUS_LABELS[status] || status || '-';
  const cls   = STATUS_BADGE_CLASS[status] || 'badge-muted';
  return `<span class="badge ${cls}">${escHtml(label)}</span>`;
}

// 서버는 UTC로 저장하므로 한국 시간으로 바꿔 보여준다
function fmtDate(dt) {
  return dt ? new Date(dt.slice(0, 19) + 'Z').toLocaleString('sv-SE', { timeZone: 'Asia/Seoul' }).slice(0, 16) : '-';
}

function escHtml(s) {
  if (s == null) return '';
  return String(s).replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;').replace(/"/g,'&quot;').replace(/'/g,'&#39;');
}

/* 사이드바 현재 메뉴 활성화 */
document.addEventListener('DOMContentLoaded', () => {
  const path = window.location.pathname;
  document.querySelectorAll('.sidebar-menu a').forEach(a => {
    const href = a.getAttribute('href');
    const exact = a.dataset.exact === 'true';
    const match = exact ? path === href : (href !== '/' && path.startsWith(href)) || (href === '/' && path === '/');
    if (match) a.classList.add('active');
  });
});

/* ── 화면 공통 도우미 ── */
const IS_ADMIN = document.querySelector('.sidebar')?.dataset.admin === 'true';
document.body.classList.toggle('is-admin', IS_ADMIN);

const $ = id => document.getElementById(id);
const val = id => $(id).value.trim();
const setVal = (id, v) => { $(id).value = v ?? ''; };
const orDash = v => v ? escHtml(v) : '<span class="text-muted">-</span>';
const showError = e => { showToast(e.message, 'error'); };
const btn = (label, onclick, kind = 'secondary') => `<button class="btn btn-xs btn-${kind}" onclick="${onclick}">${label}</button>`;
const options = (rows, value, label, placeholder) => `<option value="">${placeholder}</option>` + rows.map(r => `<option value="${value(r)}">${escHtml(label(r))}</option>`).join('');
const fillSelect = (id, rows, value, label, placeholder) => { $(id).innerHTML = options(rows, value, label, placeholder); };
const activateTab = el => el.parentElement.querySelectorAll('.tab-btn').forEach(b => b.classList.toggle('active', b === el));

// 저장 중 버튼을 여러 번 눌러도 한 번만 보낸다
let running = false;
async function run(task, message, after) {
  if (running) return;
  running = true;
  try { await task(); showToast(message); after?.(); } catch (e) { showError(e); } finally { running = false; }
}

/* 목록 */
let currentPage = 0, pageSize = 20;
async function fetchPage(path, page) {
  try {
    const data = await apiFetch('GET', `${path}&page=${page}&size=${pageSize}`);
    if (data && !data.content.length && page > 0) return fetchPage(path, page - 1);   // 마지막 페이지의 마지막 줄을 지운 경우
    currentPage = page;
    renderPagination($('pagination'), data, load, size => { pageSize = size; load(0); });
    return data;
  } catch (e) { showError(e); return null; }
}
// 칸은 글자이거나 { num }(숫자), { admin }(관리자에게만 보이는 칸)
function fillTable(rows, cells, empty, body = 'list-body') {
  const cell = c => c?.num !== undefined ? `<td class="num">${c.num}</td>` : c?.admin !== undefined ? `<td class="admin-only">${c.admin}</td>` : `<td>${c}</td>`;
  const cols = $(body).closest('table').querySelectorAll('th').length;
  $(body).innerHTML = rows.map(r => `<tr>${cells(r).map(cell).join('')}</tr>`).join('') || `<tr><td colspan="${cols}" class="empty-cell">${empty}</td></tr>`;
}

/* 오른쪽 입력 창 */
function openDrawer(title, submit = '저장') {
  $('panel-title').textContent = title; $('panel-submit').textContent = submit;
  ['side-panel', 'drawer-backdrop'].forEach(id => $(id).classList.add('open'));
}
function closeDrawer() { ['side-panel', 'drawer-backdrop'].forEach(id => $(id).classList.remove('open')); }

/* 화주: 관리자는 골라서, 화주는 자기 것만 */
async function setupShippers() {
  if (!IS_ADMIN) return;
  const list = await apiFetch('GET', '/shippers').catch(showError) || [];
  document.querySelectorAll('select[data-shipper]').forEach(el => {
    el.innerHTML = options(list, s => s.id, s => s.name, el.dataset.shipper === 'filter' ? '전체 화주' : '화주를 선택하세요');
  });
}
const shipperId = () => IS_ADMIN ? val('filter-shipper') : '';
const shipperParam = () => shipperId() ? `&accountId=${shipperId()}` : '';
function checkShipper() {
  if (!IS_ADMIN || val('p-shipper')) return true;
  showToast('화주를 선택해 주세요.', 'error');
  return false;
}

/* 재고 등록·입고·조정에 쓰는 상품과 빈 목록 */
const stock = { products: [], bins: [] };
async function loadStockOptions() {
  const id = IS_ADMIN ? val('p-shipper') : '';
  if (IS_ADMIN && !id) { stock.products = []; stock.bins = []; }
  else {
    const q = id ? `?accountId=${id}` : '';
    const [products, locations] = await Promise.all([apiFetch('GET', '/products/all' + q), apiFetch('GET', '/locations' + q)]).catch(e => { showError(e); return [[], []]; });
    stock.products = products; stock.bins = locations.filter(l => l.type === 'BIN' && l.active);
  }
  fillSelect('p-product', stock.products, p => p.id, p => `${p.sku} · ${p.name}`, IS_ADMIN && !id ? '화주를 먼저 선택하세요' : stock.products.length ? '상품을 선택하세요' : '등록된 상품이 없습니다');
  onProduct();
}
function fillBins(filter, label) {
  const bins = stock.bins.filter(filter);
  fillSelect('p-loc', bins, b => b.id, label, bins.length ? '로케이션을 선택하세요' : !val('p-product') ? '상품을 먼저 선택하세요' : '선택할 수 있는 빈이 없습니다');
}

/* 주문 */
const totalQty = o => o.items.reduce((a, i) => a + i.quantity, 0);
function itemSummary(o) {
  if (!o.items.length) return '<span class="text-danger">상품 없음</span>';
  const title = o.items.map(i => `${i.productSku} ${i.productName} ${i.quantity}개`).join('\n');
  return `<span title="${escHtml(title)}">${escHtml(o.items[0].productName)} <code>${escHtml(o.items[0].productSku)}</code>${o.items.length > 1 ? ` 외 ${o.items.length - 1}건` : ''}</span>`;
}
function act(id, base, action, message) { run(() => apiFetch('POST', `${base}/${id}/${action}`), message, () => load(currentPage)); }
function holdOrder(id, base) {
  const reason = prompt('보류 사유를 입력해 주세요.');
  if (reason === null) return;
  if (!reason.trim()) return showToast('보류 사유를 입력해 주세요.', 'error');
  run(() => apiFetch('POST', `${base}/${id}/hold`, { reason: reason.trim() }), '보류 처리되었습니다.', () => load(currentPage));
}

/* 바코드 스캔: 스캐너는 글자를 빠르게 입력하고 Enter를 누르는 키보드처럼 동작한다 */
// 한글 입력 상태로 찍으면 FD-001이 ㄹㅇ-001로 들어온다. 누른 자판의 영문으로 되돌린다.
const JAMO_KEYS = Object.fromEntries([...'ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎㅏㅐㅑㅒㅓㅔㅕㅖㅗㅛㅜㅠㅡㅣ'].map((c, i) => [c, 'rRseEfaqQtTdwWczxvgkoiOjpuPhynbml'[i]])
  .concat([['ㄳ', 'rt'], ['ㄵ', 'sw'], ['ㄶ', 'sg'], ['ㄺ', 'fr'], ['ㄻ', 'fa'], ['ㄼ', 'fq'], ['ㄽ', 'ft'], ['ㄾ', 'fx'], ['ㄿ', 'fv'], ['ㅀ', 'fg'], ['ㅄ', 'qt'], ['ㅘ', 'hk'], ['ㅙ', 'ho'], ['ㅚ', 'hl'], ['ㅝ', 'nj'], ['ㅞ', 'np'], ['ㅟ', 'nl'], ['ㅢ', 'ml']]));
const CHO = 'ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ', JUNG = 'ㅏㅐㅑㅒㅓㅔㅕㅖㅗㅘㅙㅚㅛㅜㅝㅞㅟㅠㅡㅢㅣ', JONG = ' ㄱㄲㄳㄴㄵㄶㄷㄹㄺㄻㄼㄽㄾㄿㅀㅁㅂㅄㅅㅆㅇㅈㅊㅋㅌㅍㅎ';
function toEnglishKeys(text) {
  return [...text].map(c => {
    const n = c.charCodeAt(0) - 0xAC00;
    const parts = n >= 0 && n < 11172 ? [CHO[Math.floor(n / 588)], JUNG[Math.floor(n % 588 / 28)], JONG[n % 28].trim()] : [c];
    return parts.map(p => JAMO_KEYS[p] ?? p).join('');
  }).join('');
}
const sameCode = (a, b) => !!a && (a.toUpperCase() === b.toUpperCase() || a.toUpperCase() === toEnglishKeys(b).toUpperCase());

// 처리한 결과 글을 돌려주면 입력칸 아래에 보여주고, 오류를 던지면 빨간색으로 보여준다
function onScan(id, handle) {
  const input = $(id);
  const read = async () => {
    const code = input.value.trim();
    input.value = '';
    if (!code) return;
    try { scanMessage(id, await handle(code), true); } catch (e) { scanMessage(id, e.message, false); }
  };
  input.addEventListener('keydown', e => {
    if (![e.key, e.code].some(k => k === 'Enter' || k === 'NumpadEnter')) return;
    e.preventDefault();
    e.isComposing ? setTimeout(read) : read();   // 한글 조합이 끝난 뒤에 읽는다
  });
}
function scanMessage(id, text, ok) {
  const el = $(id + '-msg');
  el.textContent = text || ''; el.className = `scan-msg ${ok ? 'ok' : 'bad'}`;
  if (text) beep(ok);
}
let audio = null;
function beep(ok) {   // 화면을 보지 않아도 알 수 있게 성공은 짧고 높게, 오류는 길고 낮게 울린다
  try {
    audio ??= new AudioContext();
    const o = audio.createOscillator(), g = audio.createGain();
    o.frequency.value = ok ? 1200 : 220; g.gain.value = .08;
    o.connect(g).connect(audio.destination);
    o.start(); o.stop(audio.currentTime + (ok ? .08 : .35));
  } catch { /* 소리를 낼 수 없는 환경 */ }
}

/* 바코드 만들기 (Code 128 B). 숫자는 검은 막대와 흰 칸의 너비를 번갈아 적은 표준 표다 */
const CODE128 = '212222222122222221121223121322131222122213122312132212221213221312231212112232122132122231113222123122123221223211221132221231213212223112312131311222321122321221312212322112322211212123212321232121111323131123131321112313132113132311211313231113231311112133112331132131113123113321133121313121211331231131213113213311213131311123311321331121312113312311332111314111221411431111111224111422121124121421141122141221112214112412122114122411142112142211241211221114413111241112134111111242121142121241114212124112124211411212421112421211212141214121412121111143111341131141114113114311411113411311113141114131311141411131211412211214211232'.match(/.{6}/g);
function barcodeSvg(code) {
  const values = [104, ...[...code].map(c => c.charCodeAt(0) - 32)];
  const widths = [...values, values.reduce((a, v, i) => a + v * Math.max(i, 1), 0) % 103].map(v => CODE128[v]).join('') + '2331112';
  let x = 10, bars = '';
  [...widths].forEach((w, i) => { if (i % 2 === 0) bars += `<rect x="${x}" width="${w}" height="50"/>`; x += +w; });
  return `<svg viewBox="0 0 ${x + 10} 50" width="${(x + 10) * 2}" role="img" aria-label="${escHtml(code)} 바코드" shape-rendering="crispEdges">${bars}</svg>`;
}
function showBarcode(code, title) {
  if (!/^[ -~]+$/.test(code)) return showToast('한글이 들어간 코드는 바코드로 만들 수 없습니다. 상품이라면 바코드 번호를 따로 등록해 주세요.', 'error');
  let d = $('barcode-dialog');
  if (!d) { d = document.createElement('dialog'); d.id = 'barcode-dialog'; document.body.appendChild(d); }
  d.innerHTML = `<div class="barcode-label"><div>${escHtml(title)}</div>${barcodeSvg(code)}<b>${escHtml(code)}</b></div>
    <div class="btn-row"><button class="btn btn-secondary" onclick="$('barcode-dialog').close()">닫기</button><button class="btn btn-primary" onclick="print()">인쇄</button></div>`;
  d.showModal();
}
