import {card, pad} from './pad.js';

const $ = id => document.getElementById(id);
const control = change => fetch('/api/controls', {method: 'PUT', headers: {'Content-Type': 'application/json'}, body: JSON.stringify(change)});
const hint = $('guess').textContent;
const drawing = pad($('pad'), ({guesses, closest, lookalikes}) => {
  $('guess').textContent = guesses[0].name;
  $('votes').replaceChildren(...guesses.map(({name, share}) => {
    const li = document.createElement('li'); li.style.setProperty('--share', share);
    li.append(Object.assign(document.createElement('span'), {textContent: name}), Object.assign(document.createElement('b'), {textContent: share < .01 ? '<1%' : `${Math.round(100 * share)}%`}));
    return li;
  }));
  $('closest').textContent = closest === guesses[0].name ? '' : `The closest doodles say ${closest}`;
  $('lookalikes').replaceChildren(...lookalikes.map(l => card(l.dots, l.name, l.name === guesses[0].name ? [166, 227, 106] : undefined)));
});
const clear = () => { drawing.clear(); $('lookalikes').replaceChildren(); $('votes').replaceChildren(); $('closest').textContent = ''; $('guess').textContent = hint; };
$('clear').onclick = clear;
$('undo').onclick = () => { if (!drawing.undo()) clear(); };

const millis = ms => ms ? `${ms.toFixed(ms < 20 ? 1 : 0)} ms` : '–';
function tell(status) {
  $('size').textContent = status.doodles.toLocaleString('en');
  if (!status.ready) $('guess').textContent = status.problem ? `No search: ${status.problem}` : status.progress < 1 ? `Fetching doodles, ${Math.round(100 * status.progress)}%` : 'Loading the doodles';
  else if (/^(Fetching|Loading)/.test($('guess').textContent)) $('guess').textContent = hint;
  $('rate').textContent = Math.round(status.perSecond);
  $('gpu').textContent = millis(status.gpuMillis);
  $('cpu').textContent = millis(status.cpuMillis);
  $('network').textContent = millis(status.networkMillis);
  $('cpu-name').textContent = `CPU, ${status.cores} threads`;
  $('ratio').textContent = status.gpuMillis && status.cpuMillis ? `${Math.round(status.cpuMillis / status.gpuMillis)} ×` : 'press CPU';
  document.querySelectorAll('[data-gpu]').forEach(b => { b.ariaPressed = String(b.dataset.gpu === String(status.onGpu)); });
  $('server-last').textContent = `WebSocket /search ${status.searches.toLocaleString('en')} searches`;
}

function connect() {
  const status = new WebSocket(`${location.protocol === 'https:' ? 'wss' : 'ws'}://${location.host}/status`);
  status.onopen = async () => {
    const {name, version, java, startMillis, pid} = await (await fetch('/api/info')).json();
    $('server').className = 'server up';
    $('server-name').textContent = `${name} ${version} is running`;
    $('server-facts').textContent = `Java ${java}, started in ${(startMillis / 1000).toFixed(1)} s, process ${pid}`;
  };
  status.onmessage = ({data}) => tell(JSON.parse(data));
  status.onclose = () => {
    $('server').className = 'server down'; $('server-name').textContent = 'Micronaut has stopped'; $('server-facts').textContent = 'waiting for it to come back'; $('server-last').textContent = '';
    setTimeout(connect, 1500);
  };
}
connect();

document.querySelectorAll('[data-gpu]').forEach(b => { b.onclick = () => control({gpu: b.dataset.gpu === 'true'}); });

const escape = s => s.replace(/[&<>]/g, c => ({'&': '&amp;', '<': '&lt;', '>': '&gt;'})[c]);
const highlight = text => escape(text).replace(
  /(\/\*[\s\S]*?\*\/|\/\/.*)|("[^"\n]*")|(@\w+)|\b(static|final|void|float|int|long|for|while|if|else|return|new|var|private|extern|unsigned|char|boolean)\b|\b(\d[\w.]*)/g,
  (all, comment, string, annotation, keyword) => `<span class="${comment ? 'c' : string || annotation ? 'a' : keyword ? 'k' : 'n'}">${all}</span>`);
let kernel;
function select(tab) {
  document.querySelectorAll('[data-tab]').forEach(b => { b.ariaSelected = String(b.dataset.tab === tab); });
  $('code').innerHTML = highlight(kernel[tab]);
  $('code').scrollTop = 0;
}
document.querySelectorAll('[data-tab]').forEach(b => { b.onclick = () => select(b.dataset.tab); });
$('show').onclick = async () => {
  const open = $('kernel').hidden;
  if (open) { kernel = await (await fetch('/api/kernel')).json(); select('java'); }
  $('kernel').hidden = !open;
  $('show').ariaPressed = String(open);
  $('show').textContent = open ? 'Hide the code' : 'Show the code';
};
