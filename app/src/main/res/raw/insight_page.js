(() => {
  if (window !== top || location.origin !== 'https://etherealnymph.github.io' ||
      !/^\/web-projects\/insight-space\/(?:index\.html)?$/.test(location.pathname)) return false;

  // Also update pages still carrying the old CSS tile or a cached favicon.
  const icon = 'data:image/svg+xml;base64,__BOOK__';
  const style = document.createElement('style');
  style.textContent = '.boot-mark,.brand__mark{font-size:0!important;color:transparent!important;' +
    'background:url("' + icon + '") center/contain no-repeat!important;border-radius:0!important;' +
    'text-shadow:none!important;box-shadow:none!important}';
  document.head.append(style);
  const favicon = document.createElement('link');
  favicon.rel = 'icon';
  favicon.type = 'image/svg+xml';
  favicon.href = icon;
  document.head.append(favicon);

  function connect(event) {
    if (event.source !== null || event.data !== 'insight-markdown-v1' || !event.ports[0]) return;
    window.removeEventListener('message', connect);
    const port = event.ports[0];
    let requested = false;
    let busy = false;

    // Wait for the previous chunk to be written before sending the next.
    function send(data) {
      return new Promise(resolve => {
        port.onmessage = reply => resolve(reply.data);
        port.postMessage(data);
      });
    }

    document.addEventListener('click', async event => {
      const el = event.target;
      if (!(el instanceof Element)) return;
      if (event.isTrusted && el.closest('[data-export-markdown]')) {
        requested = !busy;
        return;
      }
      const link = el.closest('a[download]');
      if (!requested || !link || !link.href.startsWith('blob:' + location.origin + '/') ||
          !/^insight-space-(all|visible)-\d{4}-\d{2}-\d{2}\.md$/.test(link.download)) return;
      event.preventDefault();
      requested = false;
      busy = true;
      try {
        const file = await (await fetch(link.href)).blob();
        if (!file.type.startsWith('text/markdown') || !file.size) throw Error();
        if (await send(link.download + '\n' + file.size) !== 'next') return;
        for (let offset = 0; offset < file.size; offset += 49152) {
          const chunk = file.slice(offset, offset + 49152);
          const base64 = await new Promise((resolve, reject) => {
            const reader = new FileReader();
            reader.onload = () => resolve(reader.result.split(',')[1]);
            reader.onerror = reject;
            reader.readAsDataURL(chunk);
          });
          if (await send(base64) !== 'next') break;
        }
      } catch {
        port.postMessage('abort');
      } finally {
        busy = false;
      }
    }, true);
  }
  window.addEventListener('message', connect);
  return true;
})()
