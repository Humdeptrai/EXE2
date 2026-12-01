/* Real profile/editor integration with synthetic media and API responses.
 * JSDOM_MODULE=/path/to/jsdom ESBUILD_MODULE=/path/to/esbuild node --test tests/avatar-editor.test.cjs
 */
const { test } = require('node:test');
const assert = require('node:assert/strict');
const path = require('node:path'), Module = require('node:module');
const { JSDOM } = require(process.env.JSDOM_MODULE || 'jsdom');
const { build } = require(process.env.ESBUILD_MODULE || 'esbuild');
const root = path.resolve(__dirname, '..'), req = Module.createRequire(path.join(root, 'package.json'));

async function compile(contents, api = false) {
  const built = await build({ stdin: { contents, resolveDir: root, loader: 'tsx' }, bundle: true, platform: 'node', format: 'cjs', jsx: 'automatic', write: false,
    define: { 'import.meta.env': '{}' }, external: ['react', 'react-dom', 'react-router-dom'], loader: { '.css': 'empty' },
    plugins: api ? [{ name: 'avatar-fixture', setup(b) {
      b.onResolve({ filter: /(?:^|\/)config\/axios$/ }, () => ({ path: 'api', namespace: 'fixture' }));
      b.onLoad({ filter: /.*/, namespace: 'fixture' }, () => ({ contents: 'export default globalThis.avatarApi;' }));
    } }] : [],
  });
  const mod = new Module(path.join(root, 'avatar-fixture.cjs')); mod.filename = path.join(root, 'avatar-fixture.cjs'); mod.paths = Module._nodeModulePaths(root);
  mod._compile(built.outputFiles[0].text, mod.filename); return mod.exports;
}

test('crop stays within portrait/landscape edges at every zoom and pointer scale', async () => {
  const { avatarCrop, panAvatar } = await compile(`export * from './src/features/profile/components/avatarCrop';`);
  assert.deepEqual(avatarCrop(1200, 800, { zoom: 1, x: 0, y: 0 }), { x: 200, y: 0, size: 800 });
  assert.deepEqual(avatarCrop(800, 1200, { zoom: 1, x: 0, y: 0 }), { x: 0, y: 200, size: 800 });
  for (const [w, h] of [[1200, 800], [800, 1200], [801, 801], [1, 2]]) {
    for (const zoom of [1, 1.23, 2, 4]) {
      for (const x of [-10, -1, 0, 1, 10]) {
        const c = avatarCrop(w, h, { zoom, x, y: -x });
        assert.ok(c.x >= 0 && c.y >= 0 && c.size > 0);
        assert.ok(c.x + c.size <= w + 1e-8 && c.y + c.size <= h + 1e-8, 'crop must cover the full frame without blank edges');
      }
    }
  }
  const view = { zoom: 2, x: 0, y: 0 };
  const moved = avatarCrop(1200, 800, panAvatar(1200, 800, view, 25 / 250, -50 / 250));
  assert.deepEqual(moved, { x: 360, y: 280, size: 400 });
  assert.deepEqual(panAvatar(1200, 800, view, 25 / 250, -50 / 250), panAvatar(1200, 800, view, 30 / 300, -60 / 300));
  assert.throws(() => avatarCrop(0, 800, view));
});

test('avatar selection/camera require confirmation; failed saves preserve draft and successful saves sync both profile previews', async () => {
  const dom = new JSDOM('<div id="root"></div>', { url: 'http://localhost/profile', pretendToBeVisual: true });
  for (const key of ['window', 'document', 'HTMLElement', 'HTMLInputElement', 'HTMLTextAreaElement', 'HTMLDialogElement', 'Event', 'KeyboardEvent', 'File', 'Blob', 'localStorage']) global[key] = dom.window[key];
  Object.defineProperty(global, 'navigator', { configurable: true, value: dom.window.navigator });
  global.IS_REACT_ACT_ENVIRONMENT = true;
  global.IntersectionObserver = class { observe() {} disconnect() {} };
  dom.window.HTMLDialogElement.prototype.showModal = function () { this.setAttribute('open', ''); };
  dom.window.HTMLDialogElement.prototype.close = function () { this.removeAttribute('open'); };
  const urls = new Map(), revoked = []; let sequence = 0;
  global.URL.createObjectURL = file => { const url = `blob:avatar-${++sequence}`; urls.set(url, file); return url; };
  global.URL.revokeObjectURL = url => { revoked.push(url); urls.delete(url); };
  global.Image = class {
    naturalWidth = 1200; naturalHeight = 800;
    set src(url) { queueMicrotask(() => { if (urls.get(url)?.name === 'broken.jpg') this.onerror?.(); else this.onload?.(); }); }
  };
  const draws = [], transforms = [];
  dom.window.HTMLCanvasElement.prototype.getContext = () => ({
    fillRect() {}, drawImage: (...args) => draws.push(args), translate: (...args) => transforms.push(['translate', ...args]), scale: (...args) => transforms.push(['scale', ...args]),
  });
  dom.window.HTMLCanvasElement.prototype.toBlob = function (callback, type) { queueMicrotask(() => callback(new Blob(['synthetic-square-jpeg'], { type }))); };
  dom.window.HTMLMediaElement.prototype.play = async function () {};
  Object.defineProperty(dom.window.HTMLVideoElement.prototype, 'videoWidth', { configurable: true, get: () => 1280 });
  Object.defineProperty(dom.window.HTMLVideoElement.prototype, 'videoHeight', { configurable: true, get: () => 720 });
  let cameraMode = 'pending', resolveCamera, cameraRequests = 0, stopped = 0;
  const stream = () => ({ getTracks: () => [{ stop: () => { stopped++; } }] });
  Object.defineProperty(navigator, 'mediaDevices', { configurable: true, value: { getUserMedia: async () => {
    cameraRequests++;
    if (cameraMode === 'pending') return new Promise(resolve => { resolveCamera = resolve; });
    if (cameraMode === 'denied') throw new Error('NotAllowedError');
    return stream();
  } } });

  let user = { id: 'avatar-user', fullName: 'Synthetic Avatar', email: 'avatar@example.invalid', phone: '0912345678', bio: '', location: 'Khu vực mẫu', tags: [], avatarUrl: null, profileCompleted: false, updatedAt: 'initial' };
  const uploads = [], profileWrites = []; let failUpload = false;
  global.avatarApi = { async get(url) { return { data: { result: url === '/identity/progress/profile'
    ? { eligibility: { identityStatus: 'NOT_SUBMITTED', identityVerified: false }, personal: null, progress: null } : url === '/locations/activity' ? null : [] } }; } };
  const { ProfilePage, MatchCard, AuthContext, FeedbackContext } = await compile(`export { default as ProfilePage } from './src/features/profile/pages/ProfilePage';export { default as MatchCard } from './src/features/matching/components/MatchCard';export { AuthContext } from './src/context/AuthContext';export { FeedbackContext } from './src/components/feedback/FeedbackContext';`, true);
  const React = req('react'), { act } = React, { createRoot } = req('react-dom/client'), { MemoryRouter } = req('react-router-dom');
  function Fixture() {
    const [current, setUser] = React.useState(user);
    const persist = value => { user = value; setUser(value); return value; };
    return React.createElement(MemoryRouter, null, React.createElement(AuthContext.Provider, { value: {
      user: current,
      updateProfile: async data => { profileWrites.push(data); return persist({ ...user, ...data }); },
      uploadAvatar: async file => { uploads.push(file); if (failUpload) { failUpload = false; throw Error('Synthetic upload failure'); } return persist({ ...user, avatarUrl: `/avatars/saved-${uploads.length}.jpg` }); },
      deleteAvatar: async () => persist({ ...user, avatarUrl: null }),
    } }, React.createElement(FeedbackContext.Provider, { value: { confirm: async () => false } }, React.createElement(ProfilePage))));
  }
  const renderer = createRoot(document.getElementById('root'));
  const settle = () => act(async () => { await new Promise(resolve => setTimeout(resolve, 5)); });
  const dialog = () => document.querySelector('dialog[open]');
  const button = (text, scope = document) => [...scope.querySelectorAll('button')].find(b => b.textContent === text);
  const click = async (text, scope = document) => { const b = button(text, scope); assert.ok(b, text); await act(async () => b.click()); await settle(); };
  const pick = async file => { const input = document.querySelector('input[type=file]'); Object.defineProperty(input, 'files', { configurable: true, value: [file] }); await act(async () => input.dispatchEvent(new Event('change', { bubbles: true }))); await settle(); assert.equal(input.value, '', 'same file can be chosen again'); };
  const fill = async (el, value) => act(async () => { Object.getOwnPropertyDescriptor(Object.getPrototypeOf(el), 'value').set.call(el, value); el.dispatchEvent(new Event('input', { bubbles: true })); el.dispatchEvent(new Event('change', { bubbles: true })); });
  const savedImages = () => [...document.querySelectorAll('img')].filter(img => img.getAttribute('src')?.startsWith('/avatars/'));
  try {
    await act(async () => renderer.render(React.createElement(Fixture)));
    await settle();
    const bio = document.querySelector('textarea[placeholder^="Chia sẻ"]');
    await fill(bio, 'Bản nháp cần được giữ lại');
    const file = new File(['synthetic-photo'], 'photo.jpg', { type: 'image/jpeg' });
    await pick(file);
    assert.ok(dialog()); assert.equal(uploads.length, 0); assert.equal(user.avatarUrl, null);
    assert.ok(dialog().querySelector('[aria-label="Khung căn chỉnh ảnh tròn"]'));
    await click('Hủy', dialog());
    assert.equal(dialog(), null); assert.equal(uploads.length, 0); assert.equal(user.avatarUrl, null); assert.equal(revoked.length, 1);

    await pick(file);
    await fill(dialog().querySelector('input[type=range]'), '2');
    await act(async () => dialog().querySelector('[role=group]').dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowRight', bubbles: true })));
    const stage = dialog().querySelector('[role=group]');
    stage.setPointerCapture = () => {};
    stage.getBoundingClientRect = () => ({ width: 250, height: 250 });
    const pointer = async (type, pointerId, clientX, clientY) => act(async () => {
      const event = new dom.window.MouseEvent(type, { bubbles: true, button: 0, clientX, clientY });
      Object.defineProperty(event, 'pointerId', { value: pointerId }); stage.dispatchEvent(event);
    });
    const leftBeforeDrag = parseFloat(stage.querySelector('img').style.left);
    await pointer('pointerdown', 1, 100, 100); await pointer('pointermove', 1, 125, 100); await pointer('pointerup', 1, 125, 100);
    assert.ok(parseFloat(stage.querySelector('img').style.left) > leftBeforeDrag, 'drag moves the preview image with the pointer');
    await pointer('pointerdown', 1, 100, 100); await pointer('pointerdown', 2, 150, 100); await pointer('pointermove', 2, 175, 100);
    assert.equal(dialog().querySelector('input[type=range]').value, '3', 'pinch enlarges the image');
    await pointer('pointerup', 1, 100, 100); await pointer('pointerup', 2, 175, 100);
    await fill(dialog().querySelector('input[type=range]'), '2');
    const preview = dialog().querySelector('img'), expectedWidth = 1200 / (800 / 2) * 100;
    assert.equal(parseFloat(preview.style.width), expectedWidth);
    failUpload = true;
    await act(async () => {
      const save = button('Lưu ảnh đại diện', dialog()); save.click(); save.click();
    }); await settle();
    assert.ok(dialog()); assert.ok(dialog().querySelector('[role=alert]')); assert.equal(user.avatarUrl, null);
    assert.equal(savedImages().length, 0); assert.equal(uploads.length, 1);
    assert.equal(bio.value, 'Bản nháp cần được giữ lại');
    await click('Lưu ảnh đại diện', dialog());
    assert.equal(dialog(), null); assert.equal(uploads.length, 2);
    assert.equal(uploads[1].type, 'image/jpeg'); assert.equal(uploads[1].name, 'avatar.jpg');
    assert.deepEqual(savedImages().map(img => img.getAttribute('src')), [user.avatarUrl, user.avatarUrl]);
    await act(async () => savedImages()[0].closest('button').click());
    assert.equal(dialog().querySelector('.hf-identity-viewer-stage img').getAttribute('src'), user.avatarUrl);
    await act(async () => dialog().querySelector('[aria-label="Phóng to"]').click());
    assert.equal(dialog().querySelector('select').value, '1.25');
    await act(async () => dialog().querySelector('[aria-label="Đóng ảnh"]').click());
    assert.equal(dialog(), null); assert.equal(document.body.style.overflow, '');
    assert.equal(bio.value, 'Bản nháp cần được giữ lại'); assert.equal(user.bio, ''); assert.equal(profileWrites.length, 0);
    const [, sx, sy, sw, sh, dx, dy, dw, dh] = draws.find(d => d.length === 9);
    assert.ok(sx < 400); assert.equal(sy, 200); assert.equal(sw, 400); assert.equal(sh, 400);
    assert.deepEqual([dx, dy, dw, dh], [0, 0, 768, 768]);
    await click('Xóa ảnh'); assert.equal(savedImages().length, 0); assert.equal(user.avatarUrl, null);

    await click('Chụp ảnh'); assert.equal(cameraRequests, 1);
    await click('Hủy', dialog());
    await act(async () => resolveCamera(stream())); await settle();
    assert.ok(stopped >= 1, 'late camera permission must not leave the camera on'); assert.equal(uploads.length, 2);
    cameraMode = 'denied'; await click('Chụp ảnh'); assert.ok(dialog().querySelector('[role=alert]')); assert.equal(button('Chụp ảnh', dialog()).disabled, true);
    cameraMode = 'ready'; await click('Thử lại camera', dialog());
    await act(async () => dialog().querySelector('video').dispatchEvent(new Event('loadeddata')));
    await click('Chụp ảnh', dialog());
    assert.ok(dialog().querySelector('[aria-label="Khung căn chỉnh ảnh tròn"]')); assert.equal(dialog().querySelector('video'), null);
    assert.equal(uploads.length, 2); assert.ok(transforms.some(t => t[0] === 'scale' && t[1] === -1));
    const stopsBeforeRetake = stopped;
    await click('Chụp lại', dialog());
    await act(async () => dialog().querySelector('video').dispatchEvent(new Event('loadeddata')));
    await click('Chụp ảnh', dialog()); assert.ok(stopped > stopsBeforeRetake);
    await click('Lưu ảnh đại diện', dialog());
    assert.equal(uploads.length, 3); assert.equal(savedImages().length, 2); assert.equal(dialog(), null);
    await pick(new File(['x'], 'wrong.txt', { type: 'text/plain' })); assert.equal(dialog(), null); assert.equal(uploads.length, 3);
    await pick(new File(['x'], 'broken.jpg', { type: 'image/jpeg' }));
    assert.ok(dialog().querySelector('[role=alert]')); assert.equal(button('Lưu ảnh đại diện', dialog()).disabled, true);
    await click('Hủy', dialog());
    assert.equal(document.body.style.overflow, ''); assert.equal(urls.size, 0, 'release every local preview URL');
    const match = { id: 'match-fixture', status: 'ACTIVE', counterpart: { fullName: 'Đối tác', avatarUrl: null }, scheduledDate: '2026-12-02', startTime: '12:00', budgetType: 'FIXED', budgetAmount: 100000, location: 'Khu vực mẫu', jobTitle: 'Việc mẫu' };
    const renderMatch = async data => act(async () => renderer.render(React.createElement(MemoryRouter, null, React.createElement(MatchCard, { match: data, perspective: 'CONSUMER' }))));
    await renderMatch(match);
    assert.equal(document.querySelector('[title="Xem ảnh đại diện"]'), null, 'no viewer for a counterpart whose avatar is hidden');
    await renderMatch({ ...match, connectionSucceeded: true, counterpart: { ...match.counterpart, avatarUrl: '/avatars/counterpart.jpg' } });
    await act(async () => document.querySelector('[title="Xem ảnh đại diện"]').click());
    assert.equal(dialog().querySelector('.hf-identity-viewer-stage img').getAttribute('src'), '/avatars/counterpart.jpg');
    await act(async () => dialog().dispatchEvent(new Event('cancel', { cancelable: true })));
    assert.equal(dialog(), null); assert.equal(document.body.style.overflow, '');
  } finally {
    await act(async () => renderer.unmount()); dom.window.close(); delete global.avatarApi;
  }
});
