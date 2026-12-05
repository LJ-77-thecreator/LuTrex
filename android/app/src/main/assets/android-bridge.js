/* LuTrex Android app: makes downloads and alerts work inside the app. */
(function () {
  if (window.__lutrexAndroid) return;
  window.__lutrexAndroid = true;
  var B = window.LuTrexAndroid;
  if (!B) return;

  // Remember blobs so "Save" links still work after the page revokes the URL.
  var blobs = {};
  var origCreate = URL.createObjectURL;
  URL.createObjectURL = function (o) {
    var u = origCreate.call(URL, o);
    try { if (o instanceof Blob) blobs[u] = o; } catch (e) {}
    return u;
  };

  function save(href, name) {
    var p = blobs[href] ? Promise.resolve(blobs[href]) : fetch(href).then(function (r) { return r.blob(); });
    p.then(function (b) {
      return new Promise(function (res, rej) {
        var fr = new FileReader();
        fr.onload = function () { res([b, fr.result]); };
        fr.onerror = rej;
        fr.readAsDataURL(b);
      });
    }).then(function (a) {
      var d = String(a[1]);
      B.saveFile(name || 'download', a[0].type || '', d.substring(d.indexOf(',') + 1));
    }).catch(function () { B.toast('Could not save the file'); });
  }

  function handle(a) {
    if (a && a.hasAttribute && a.hasAttribute('download') && a.href) {
      var name = a.getAttribute('download') || decodeURIComponent((a.href.split('?')[0].split('/').pop()) || 'download');
      save(a.href, name);
      return true;
    }
    return false;
  }

  var origClick = HTMLAnchorElement.prototype.click;
  HTMLAnchorElement.prototype.click = function () {
    if (handle(this)) return;
    return origClick.apply(this, arguments);
  };
  document.addEventListener('click', function (e) {
    var a = e.target && e.target.closest && e.target.closest('a[download]');
    if (a && handle(a)) { e.preventDefault(); e.stopPropagation(); }
  }, true);

  // Alerts while LuTrex is open -> real Android notifications.
  function notify(title, o) {
    o = o || {};
    B.notify(String(title || 'LuTrex'), String(o.body || ''), String(o.tag || ''));
  }
  function N(title, o) { notify(title, o); }
  Object.defineProperty(N, 'permission', { get: function () { return B.notifyPermission(); } });
  N.requestPermission = function (cb) {
    return new Promise(function (res) {
      window.__lutrexPerm = function (p) { try { if (cb) cb(p); } catch (e) {} res(p); };
      B.requestNotify();
    });
  };
  N.prototype.close = function () {};
  try { window.Notification = N; } catch (e) {}
  if (window.ServiceWorkerRegistration) {
    ServiceWorkerRegistration.prototype.showNotification = function (t, o) { notify(t, o); return Promise.resolve(); };
  }
})();
