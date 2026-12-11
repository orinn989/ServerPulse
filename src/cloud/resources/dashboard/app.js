'use strict';
const get = id => document.getElementById(id);
const colors = ['#82ddc7', '#f9b868'];
const stamp = new Intl.DateTimeFormat(undefined, { dateStyle: 'short', timeStyle: 'short' });
let token = '', series = [], generation = 0;

async function api(path, key = token) {
  const response = await fetch(path, { headers: { Authorization: 'Bearer ' + key }, cache: 'no-store' });
  if (response.status === 401 || response.status === 403) throw new Error('Check your operator token and its permissions.');
  if (!response.ok) throw new Error('ServerPulse Cloud could not load the requested data.');
  return response.json();
}

function servers(options) {
  get('server').replaceChildren(...options.map(s => new Option(s.label, s.id)));
  get('compare').replaceChildren(new Option('None', ''), ...options.map(s => new Option(s.label, s.id)));
}

get('connect').addEventListener('submit', async event => {
  event.preventDefault();
  const input = get('token');
  const value = input.value.trim();
  const button = event.currentTarget.querySelector('button');
  button.disabled = true;
  try {
    const available = await api('/v1/servers', value);
    token = value;
    input.value = '';
    servers(available);
    get('login').hidden = true;
    get('dashboard').hidden = false;
    await refresh();
  } catch (error) {
    get('notice').textContent = error.message;
  } finally {
    button.disabled = false;
  }
});

function signout() {
  generation++;
  token = '';
  series = [];
  servers([]);
  get('incidents').replaceChildren();
  get('legend').textContent = '';
  get('notice').textContent = '';
  get('dashboard').hidden = true;
  get('login').hidden = false;
  get('token').focus();
}

function selection() {
  const primary = get('server').selectedOptions[0], compare = get('compare').selectedOptions[0];
  return [primary, compare].filter(option => option?.value)
    .filter((option, i, all) => !i || option.value !== all[0].value)
    .map(option => ({ id: option.value, name: option.textContent, samples: [] }));
}

async function refresh() {
  const attempt = ++generation;
  const selected = selection();
  get('notice').textContent = selected.length ? 'Loading telemetry…' : 'No servers are enrolled in this workspace.';
  if (!selected.length) {
    series = [];
    render([]);
    return;
  }
  try {
    const [samples, incidents] = await Promise.all([
      Promise.all(selected.map(s => api('/v1/servers/' + s.id + '/samples'))),
      api('/v1/servers/' + selected[0].id + '/incidents')
    ]);
    if (attempt !== generation) return;
    series = selected.map((s, i) => ({ ...s, samples: samples[i] }));
    render(incidents);
    get('notice').textContent = '';
  } catch (error) {
    if (attempt === generation) get('notice').textContent = error.message;
  }
}

get('older').addEventListener('click', async () => {
  const attempt = generation, button = get('older');
  button.disabled = true;
  try {
    const pages = await Promise.all(series.map(s => s.samples.length
      ? api('/v1/servers/' + s.id + '/samples?' + new URLSearchParams({
        before: s.samples.at(-1).capturedAt, beforeId: s.samples.at(-1).id
      })) : []));
    if (attempt !== generation) return;
    series = series.map((s, i) => ({ ...s, samples: [...s.samples, ...pages[i]].slice(0, 1200) }));
    get('notice').textContent = pages.some(page => page.length) ? '' : 'No earlier samples found.';
    draw();
  } catch (error) {
    if (attempt === generation) get('notice').textContent = error.message;
  } finally {
    button.disabled = !series.some(s => s.samples.length > 0 && s.samples.length < 1200);
  }
});

function render(incidents) {
  const latest = series[0]?.samples[0];
  for (const [id, value, unit] of [['tps', latest?.tps, ''], ['mspt', latest?.mspt, ' ms'],
    ['heap', latest?.heapPercent, '%'], ['players', latest?.players, '']]) {
    get(id).textContent = Number.isFinite(value) ? (id === 'players' ? value : value.toFixed(1)) + unit : '—';
  }
  const rows = incidents.map(item => {
    const row = document.createElement('tr');
    for (const value of [item.signal, stamp.format(item.openedAt), item.openValue ?? '—',
      item.closedAt ? 'Recovered · ' + stamp.format(item.closedAt) : 'Open']) {
      row.insertCell().textContent = value;
    }
    return row;
  });
  if (!rows.length) {
    const row = document.createElement('tr');
    const cell = row.insertCell();
    cell.colSpan = 4;
    cell.textContent = 'No incidents recorded.';
    rows.push(row);
  }
  get('incidents').replaceChildren(...rows);
  get('older').disabled = !series.some(s => s.samples.length);
  draw();
}

function draw() {
  const canvas = get('chart'), ratio = window.devicePixelRatio || 1;
  const width = canvas.clientWidth, height = canvas.clientHeight;
  if (!width) return;
  canvas.width = width * ratio;
  canvas.height = height * ratio;
  const context = canvas.getContext('2d');
  context.scale(ratio, ratio);
  context.font = '12px system-ui';
  context.fillStyle = '#aec2d0';
  const points = series.flatMap(s => s.samples).filter(p => Number.isFinite(p.mspt));
  if (!points.length) {
    context.fillText('No MSPT samples available.', 12, 26);
    get('legend').textContent = '';
    return;
  }
  const first = Math.min(...points.map(p => p.capturedAt)), last = Math.max(...points.map(p => p.capturedAt));
  const peak = Math.max(50, ...points.map(p => p.mspt));
  const x = time => 48 + (width - 64) * (time - first) / Math.max(1, last - first);
  const y = value => 12 + (height - 44) * (1 - value / peak);
  for (let step = 0; step <= 4; step++) {
    const value = peak * step / 4;
    context.strokeStyle = '#3a4e5e';
    context.beginPath();
    context.moveTo(48, y(value));
    context.lineTo(width - 16, y(value));
    context.stroke();
    context.fillText(value.toFixed(0) + ' ms', 0, y(value) + 4);
  }
  series.forEach((s, i) => {
    context.strokeStyle = colors[i];
    context.fillStyle = colors[i];
    context.lineWidth = 2;
    context.beginPath();
    let connected = false;
    for (const point of s.samples.toReversed()) {
      if (!Number.isFinite(point.mspt)) { connected = false; continue; }
      if (connected) context.lineTo(x(point.capturedAt), y(point.mspt));
      else context.moveTo(x(point.capturedAt), y(point.mspt));
      context.fillRect(x(point.capturedAt) - 1, y(point.mspt) - 1, 2, 2);
      connected = true;
    }
    context.stroke();
  });
  context.fillStyle = '#aec2d0';
  context.fillText(stamp.format(first), 48, height - 6);
  if (last > first && width > 370) {
    const label = stamp.format(last);
    context.fillText(label, width - 16 - context.measureText(label).width, height - 6);
  }
  get('legend').textContent = series.map((s, i) => (i ? 'Amber' : 'Green') + ' · ' + s.name).join('    ');
}

get('server').addEventListener('change', refresh);
get('compare').addEventListener('change', refresh);
get('refresh').addEventListener('click', refresh);
get('signout').addEventListener('click', signout);
new ResizeObserver(draw).observe(get('chart'));
