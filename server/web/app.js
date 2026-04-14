const state = {
  photos: [],
  dragId: null,
};

const grid = document.getElementById('photo-grid');
const uploadZone = document.getElementById('upload-zone');
const uploadInput = document.getElementById('upload-input');
const uploadStatus = document.getElementById('upload-status');
const settingsModal = document.getElementById('settings-modal');
const settingsForm = document.getElementById('settings-form');

document.getElementById('open-settings').addEventListener('click', openSettings);
document.getElementById('close-settings').addEventListener('click', closeSettings);
settingsModal.addEventListener('click', (event) => {
  if (event.target === settingsModal) {
    closeSettings();
  }
});
settingsForm.addEventListener('submit', saveSettings);

uploadInput.addEventListener('change', () => uploadFiles(uploadInput.files));
uploadZone.addEventListener('dragover', (event) => {
  event.preventDefault();
  uploadZone.classList.add('dragging');
});
uploadZone.addEventListener('dragleave', () => uploadZone.classList.remove('dragging'));
uploadZone.addEventListener('drop', (event) => {
  event.preventDefault();
  uploadZone.classList.remove('dragging');
  uploadFiles(event.dataTransfer.files);
});

loadPhotos();

async function loadPhotos() {
  const response = await fetch('/api/photos/all');
  state.photos = await response.json();
  renderPhotos();
}

function renderPhotos() {
  if (!state.photos.length) {
    grid.innerHTML = '<p class="empty">暂无照片</p>';
    return;
  }

  grid.innerHTML = state.photos.map((photo) => `
    <article class="card" draggable="true" data-id="${photo.id}">
      <img src="${photo.url}" alt="${escapeHtml(photo.original_name)}" loading="lazy">
      <div class="card-bar">
        <label class="toggle"><input type="checkbox" ${photo.enabled ? 'checked' : ''} data-action="toggle" data-id="${photo.id}"><span>${photo.enabled ? '启用' : '禁用'}</span></label>
        <button class="danger-button" type="button" data-action="delete" data-id="${photo.id}">删除</button>
      </div>
    </article>
  `).join('');

  grid.querySelectorAll('[data-action="toggle"]').forEach((input) => {
    input.addEventListener('change', onToggle);
  });
  grid.querySelectorAll('[data-action="delete"]').forEach((button) => {
    button.addEventListener('click', onDelete);
  });
  grid.querySelectorAll('.card').forEach((card) => {
    card.addEventListener('dragstart', onDragStart);
    card.addEventListener('dragover', onDragOver);
    card.addEventListener('drop', onDrop);
    card.addEventListener('dragend', () => { state.dragId = null; });
  });
}

async function uploadFiles(files) {
  if (!files || !files.length) {
    return;
  }

  const data = new FormData();
  Array.from(files).forEach((file) => data.append('photos', file));

  uploadStatus.textContent = `正在上传 ${files.length} 张照片...`;

  try {
    await fetch('/api/photos/upload', { method: 'POST', body: data });
    uploadInput.value = '';
    uploadStatus.textContent = '上传完成';
    await loadPhotos();
  } catch {
    uploadStatus.textContent = '上传失败';
  }
}

async function onToggle(event) {
  const id = event.target.dataset.id;
  const enabled = event.target.checked;
  await fetch(`/api/photos/${id}`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ enabled }),
  });
  const photo = state.photos.find((item) => String(item.id) === id);
  if (photo) {
    photo.enabled = enabled;
  }
  event.target.nextElementSibling.textContent = enabled ? '启用' : '禁用';
}

async function onDelete(event) {
  const id = event.target.dataset.id;
  if (!window.confirm('确定删除这张照片？')) {
    return;
  }
  await fetch(`/api/photos/${id}`, { method: 'DELETE' });
  state.photos = state.photos.filter((photo) => String(photo.id) !== id);
  renderPhotos();
}

function onDragStart(event) {
  state.dragId = event.currentTarget.dataset.id;
}

function onDragOver(event) {
  event.preventDefault();
}

async function onDrop(event) {
  event.preventDefault();
  const targetId = event.currentTarget.dataset.id;
  if (!state.dragId || state.dragId === targetId) {
    return;
  }

  const fromIndex = state.photos.findIndex((photo) => String(photo.id) === state.dragId);
  const toIndex = state.photos.findIndex((photo) => String(photo.id) === targetId);
  if (fromIndex < 0 || toIndex < 0) {
    return;
  }

  const [moved] = state.photos.splice(fromIndex, 1);
  state.photos.splice(toIndex, 0, moved);
  state.photos = state.photos.map((photo, index) => ({ ...photo, sort_order: index + 1 }));
  renderPhotos();

  await fetch('/api/photos/reorder', {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(state.photos.map((photo) => ({ id: photo.id, sort_order: photo.sort_order }))),
  });
}

async function openSettings() {
  const response = await fetch('/api/settings');
  const settings = await response.json();
  Object.entries(settings).forEach(([key, value]) => {
    if (settingsForm.elements[key]) {
      settingsForm.elements[key].value = value;
    }
  });
  settingsModal.classList.remove('hidden');
}

function closeSettings() {
  settingsModal.classList.add('hidden');
}

async function saveSettings(event) {
  event.preventDefault();
  const data = Object.fromEntries(new FormData(settingsForm).entries());
  await fetch('/api/settings', {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(data),
  });
  closeSettings();
}

function escapeHtml(value) {
  return value
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#39;');
}
