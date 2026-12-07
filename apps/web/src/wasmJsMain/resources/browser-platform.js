/* File capabilities are kept in memory. Reloading never grants access without another picker. */
(() => {
  'use strict';
  const handles = new Map();
  // HTTP LAN deployments do not expose Clipboard.writeText; retain user-triggered copying.
  if (!navigator.clipboard) Object.defineProperty(navigator, 'clipboard', {value:{writeText(text) {
    return new Promise((resolve,reject) => {
      const active=document.activeElement, field=document.createElement('textarea');
      field.value=text; field.style.cssText='position:fixed;left:-9999px'; document.body.appendChild(field); field.select();
      try { document.execCommand('copy') ? resolve() : reject(Error('Copy was blocked')); }
      catch(e) { reject(e); } finally { field.remove(); active?.focus(); }
    });
  }}});
  const directories = new Map();
  const identity = () => (globalThis.crypto?.randomUUID?.() || `${Date.now()}-${Math.random()}`);
  const fail = message => {
    if (window.__skaldoriaError) window.__skaldoriaError(String(message));
    else { window.__skaldoriaPendingError = String(message); }
  };
  const cancelled = e => e?.name === 'AbortError';
  const failure = (e, handler) => { if (!cancelled(e)) handler(e?.message || String(e)); };
  const input = (accept, directory, done, failed) => {
    const element = document.createElement('input');
    element.type = 'file'; element.accept = accept; element.hidden = true;
    element.multiple = directory;
    if (directory) element.setAttribute('webkitdirectory', '');
    document.body.appendChild(element);
    element.onchange = () => { Promise.resolve(done(Array.from(element.files))).catch(e => failure(e, failed)).finally(() => element.remove()); };
    element.oncancel = () => element.remove();
    element.click();
  };
  const download = (name, data, mime) => {
    const url = URL.createObjectURL(new Blob([data], {type: mime}));
    const anchor = document.createElement('a'); anchor.href = url; anchor.download = name;
    document.body.appendChild(anchor); anchor.click(); anchor.remove();
    setTimeout(() => URL.revokeObjectURL(url), 60000);
  };
  const readFile = async (file, path, imported) => {
    // Relative image links are served by object URLs, never by native file URLs.
    if (/\.(png|jpg|jpeg|gif|svg|webp|avif)$/i.test(file.name)) {
      const url = URL.createObjectURL(file);
      window.__skaldoriaAssets.set(path, url);
    } else { imported(path, await file.text()); }
  };
  const MIME_BY_EXT = {
    '.md': 'text/markdown',
    '.markdown': 'text/markdown',
    '.txt': 'text/plain',
    '.mdpres': 'application/json',
    '.mdproj': 'application/json',
    '.json': 'application/json',
    '.canvas': 'application/json',
    '.html': 'text/html',
    '.htm': 'text/html',
    '.pdf': 'application/pdf',
    '.zip': 'application/zip',
  };
  const SAVE_TYPES_BY_EXT = {
    '.md': { description: 'Markdown Files', extensions: ['.md', '.markdown'] },
    '.markdown': { description: 'Markdown Files', extensions: ['.md', '.markdown'] },
    '.canvas': { description: 'Skaldoria Canvas', extensions: ['.canvas'] },
    '.mdpres': { description: 'Deck Project', extensions: ['.mdpres', '.mdproj', '.json'] },
    '.mdproj': { description: 'Deck Project', extensions: ['.mdproj', '.mdpres', '.json'] },
    '.json': { description: 'JSON Files', extensions: ['.json'] },
    '.html': { description: 'HTML Presentation', extensions: ['.html', '.htm'] },
    '.htm': { description: 'HTML Presentation', extensions: ['.html', '.htm'] },
    '.txt': { description: 'Text Document', extensions: ['.txt'] },
  };
  const parseExtensions = raw => Array.from(new Set(
    String(raw || '').split(',')
      .map(token => token.trim().toLowerCase())
      .filter(token => /^\.[a-z0-9]{1,16}$/.test(token))
  ));
  const groupAcceptByMime = extensions => {
    const accept = {};
    for (const ext of extensions) {
      const mime = MIME_BY_EXT[ext] || 'text/plain';
      (accept[mime] ||= []).push(ext);
    }
    return accept;
  };
  const buildOpenPickerOptions = (rawAccept, description) => {
    const extensions = parseExtensions(rawAccept);
    if (!extensions.length) return {};
    const types = [{
      description: description || 'Supported Files',
      accept: groupAcceptByMime(extensions),
    }];
    const mdExts = extensions.filter(ext => ext === '.md' || ext === '.markdown');
    const projExts = extensions.filter(ext => ext === '.mdpres' || ext === '.mdproj' || ext === '.json');
    if (mdExts.length && projExts.length) {
      types.push({ description: 'Markdown Files', accept: groupAcceptByMime(mdExts) });
      types.push({ description: 'Deck Projects', accept: groupAcceptByMime(projExts) });
    }
    return { types, excludeAcceptAllOption: false };
  };
  const buildSavePickerOptions = name => {
    const options = { suggestedName: name };
    const dot = String(name || '').lastIndexOf('.');
    if (dot <= 0) return options;
    const spec = SAVE_TYPES_BY_EXT[name.slice(dot).toLowerCase()];
    if (spec) {
      options.types = [{ description: spec.description, accept: groupAcceptByMime(spec.extensions) }];
      options.excludeAcceptAllOption = false;
    }
    return options;
  };
  window.__skaldoriaAssets = new Map();
  window.skaldoriaFiles = {
    fail,
    readStorage(key) { try { return localStorage.getItem(key) || ''; } catch(e) { fail('Browser storage is unavailable: ' + e.message); return ''; } },
    writeStorage(key, value) { try { localStorage.setItem(key, value); } catch(e) { fail('Draft could not be saved. Download your work: ' + e.message); } },
    async open(accept, description, opened, failed) {
      if (typeof description === 'function') {
        failed = opened;
        opened = description;
        description = '';
      }
      try {
        if (window.showOpenFilePicker) {
          const [handle] = await showOpenFilePicker(buildOpenPickerOptions(accept, description));
          const file = await handle.getFile(); const path = `files/${identity()}/${file.name}`;
          handles.set(path, handle); opened(path, await file.text());
        } else { input(accept, false, async files => {
          if (files[0]) opened(`files/${identity()}/${files[0].name}`, await files[0].text());
        }, failed); }
      } catch(e) { failure(e, failed); }
    },
    async project(imported, opened, failed) {
      try {
        if (window.showDirectoryPicker) {
          const handle = await showDirectoryPicker({mode:'readwrite'});
          const root = `projects/${identity()}/${handle.name}`; directories.set(root, handle);
          const walk = async (directory, prefix) => {
            for await (const [name, item] of directory.entries()) {
              if (item.kind === 'directory') await walk(item, `${prefix}/${name}`);
              else { const path = `${prefix}/${name}`; handles.set(path,item); await readFile(await item.getFile(), path, imported); }
            }
          };
          await walk(handle, root); opened(root);
        } else { input('', true, async files => {
          if (!files.length) return;
          const prefix = `projects/${identity()}`;
          for (const file of files) await readFile(file, `${prefix}/${file.webkitRelativePath}`, imported);
          opened(`${prefix}/${files[0].webkitRelativePath.split('/')[0]}`);
        }, failed); }
      } catch(e) { failure(e, failed); }
    },
    async chooseSave(path, name, chosen, failed) {
      try {
        if (handles.has(path)) { chosen(path); return; }
        if (window.showSaveFilePicker) {
          const handle = await showSaveFilePicker(buildSavePickerOptions(name));
          path = `files/${identity()}/${handle.name}`; handles.set(path,handle);
        } else { path = `downloads/${identity()}/${name}`; }
        chosen(path);
      } catch(e) { failure(e,failed); }
    },
    async save(path, name, text, saved, failed) {
      try {
        let handle = handles.get(path);
        if (!handle && window.showSaveFilePicker && !path.startsWith('downloads/')) {
          handle = await showSaveFilePicker(buildSavePickerOptions(name));
          path = `files/${identity()}/${handle.name}`;
        }
        if (handle) {
          const writer = await handle.createWritable();
          try { await writer.write(text); await writer.close(); } catch(e) { await writer.abort().catch(() => {}); throw e; }
          handles.set(path, handle);
        } else { download(name,text,'text/plain;charset=utf-8'); path ||= `files/${identity()}/${name}`; }
        saved(path);
      } catch(e) { failure(e, failed); }
    },
    async saveProject(root, entries, saved, failed) {
      try {
        const files = JSON.parse(entries);
        const directory = directories.get(root);
        if (!directory) {
          // A single portable archive avoids browsers blocking a series of downloads.
          const {zipStore} = window.skaldoriaFiles;
          const entries = files.map(f => [f.path, new TextEncoder().encode(f.text)]);
          for (const [path,url] of window.__skaldoriaAssets) {
            if(path.startsWith(root+'/')) entries.push([path.slice(root.length+1),new Uint8Array(await (await fetch(url)).arrayBuffer())]);
          }
          download(root.split('/').pop() + '.zip', zipStore(entries), 'application/zip');
        } else {
          for (const entry of files) {
            const parts = entry.path.split('/'); let parent = directory;
            if (parts.some(p => !p || p === '..' || p === '.')) throw Error('Invalid project path');
            for (const segment of parts.slice(0,-1)) parent = await parent.getDirectoryHandle(segment,{create:true});
            const handle = await parent.getFileHandle(parts.at(-1),{create:true});
            const writer = await handle.createWritable();
            try { await writer.write(entry.text); await writer.close(); } catch(e) { await writer.abort().catch(() => {}); throw e; }
            handles.set(`${root}/${entry.path}`, handle);
          }
        }
        saved();
      } catch(e) { failure(e,failed); }
    },
    download,
    binary(name, base64, mime) { download(name, Uint8Array.from(atob(base64), c => c.charCodeAt(0)), mime); },
    resolveImage(path, base) {
      if (/^(https?:|data:|blob:)/i.test(path)) return path;
      return window.__skaldoriaAssets.get(`${base}/${path.replace(/^\.\//,'')}`) || new URL(path, /^https?:/.test(base) ? base+'/' : location.href).href;
    },
    // PKZIP stored entries, with CRC32 and UTF-8 filenames. Used for project and slide bundles.
    zipStore(entries) {
      const parts = [], central = []; let offset = 0, size = 0;
      const header = n => new Uint8Array(n);
      const view = a => new DataView(a.buffer);
      for (const [path, bytes] of entries) {
        const name = new TextEncoder().encode(path); let crc = -1;
        for (const b of bytes) { crc ^= b; for (let j=0;j<8;j++) crc = (crc>>>1) ^ (0xedb88320 & -(crc&1)); } crc = (crc ^ -1)>>>0;
        const local=header(30), l=view(local); l.setUint32(0,0x04034b50,true); l.setUint16(4,20,true); l.setUint16(6,0x800,true);
        l.setUint32(14,crc,true); l.setUint32(18,bytes.length,true); l.setUint32(22,bytes.length,true); l.setUint16(26,name.length,true);
        parts.push(local,name,bytes);
        const cd=header(46), c=view(cd); c.setUint32(0,0x02014b50,true); c.setUint16(4,20,true); c.setUint16(6,20,true); c.setUint16(8,0x800,true);
        c.setUint32(16,crc,true); c.setUint32(20,bytes.length,true); c.setUint32(24,bytes.length,true); c.setUint16(28,name.length,true); c.setUint32(42,offset,true);
        central.push(cd,name); size += cd.length + name.length; offset += local.length + name.length + bytes.length;
      }
      const end=header(22), e=view(end); e.setUint32(0,0x06054b50,true); e.setUint16(8,entries.length,true); e.setUint16(10,entries.length,true); e.setUint32(12,size,true); e.setUint32(16,offset,true);
      const result=new Uint8Array(offset+size+end.length); let pos=0;
      for (const part of [...parts,...central,end]) { result.set(part,pos); pos+=part.length; } return result;
    }
  };
})();
