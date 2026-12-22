/** A canvas to draw on, wired to /search. answered gets each answer. */
export function pad(canvas, answered) {
  const context = canvas.getContext('2d');
  let lines = [], line = null, socket, dirty = false;
  const connect = () => {
    socket = new WebSocket(`${location.protocol === 'https:' ? 'wss' : 'ws'}://${location.host}/search`);
    socket.onopen = () => { dirty = lines.length > 0; };
    socket.onmessage = ({data}) => { if (lines.length) answered(JSON.parse(data)); };
    socket.onclose = () => { setTimeout(connect, 1500); };
  };
  connect();
  const open = () => socket.readyState === WebSocket.OPEN;
  setInterval(() => {
    if (!dirty || !open()) return;
    dirty = false;
    socket.send(lines.map(l => l.map(v => Math.round(v)).join(' ')).join('|'));
  }, 80);
  const paint = () => {
    context.clearRect(0, 0, canvas.width, canvas.height);
    context.strokeStyle = '#e8edf3'; context.lineWidth = canvas.width / 45; context.lineCap = context.lineJoin = 'round';
    for (const l of lines) { context.beginPath(); context.moveTo(l[0], l[1]); context.lineTo(l[0], l[1]); for (let i = 2; i < l.length; i += 2) context.lineTo(l[i], l[i + 1]); context.stroke(); }
  };
  const at = e => { const r = canvas.getBoundingClientRect(); return [(e.clientX - r.left) / r.width * canvas.width, (e.clientY - r.top) / r.height * canvas.height]; };
  canvas.onpointerdown = e => { canvas.setPointerCapture(e.pointerId); line = at(e); if (lines.length < 80) lines.push(line); paint(); };
  canvas.onpointermove = e => {
    if (!line) return;
    const [x, y] = at(e);
    if (Math.hypot(x - line.at(-2), y - line.at(-1)) < 3 || line.length > 600) return;
    line.push(x, y); dirty = true; paint();
  };
  canvas.onpointerup = canvas.onpointercancel = () => { line = null; };
  return {
    clear() { lines = []; line = null; dirty = false; paint(); },
    undo() { lines.pop(); dirty = lines.length > 0; paint(); return lines.length; },
  };
}

/** Paints a doodle, 784 grey values in base64, onto a small canvas. */
export function doodle(dots, colour = [232, 237, 243]) {
  const canvas = document.createElement('canvas'), context = canvas.getContext('2d'), grey = Uint8Array.from(atob(dots), c => c.charCodeAt(0));
  canvas.width = canvas.height = 28;
  const image = context.createImageData(28, 28);
  for (let i = 0; i < 784; i++) image.data.set([...colour, grey[i]], 4 * i);
  context.putImageData(image, 0, 0);
  return canvas;
}

export const card = (dots, name, colour) => {
  const figure = document.createElement('figure');
  figure.append(doodle(dots, colour), Object.assign(document.createElement('figcaption'), {textContent: name}));
  return figure;
};
