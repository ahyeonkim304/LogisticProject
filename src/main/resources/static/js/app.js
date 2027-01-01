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
  fillSelect('p-loc', bins, b => b.id, label, !val('p-product') ? '상품을 먼저 선택하세요' : bins.length ? '로케이션을 선택하세요' : '선택할 수 있는 빈이 없습니다');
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
