(function () {
  var N = '__NAME__', K = '__KEY__';
  var W = window, D = document;
  var bridge = W[N];
  if (!bridge) return;
  try { delete W[N]; } catch (e) {}
  try { Object.defineProperty(W, N, { value: undefined, configurable: true }); delete W[N]; } catch (e) {}
  try {
    if (W.Navigator && !('globalPrivacyControl' in W.Navigator.prototype)) {
      Object.defineProperty(W.Navigator.prototype, 'globalPrivacyControl', { get: function () { return true; }, configurable: true, enumerable: true });
    }
  } catch (e) {}
  var data;
  try { data = JSON.parse(bridge.init(K, location.href) || 'null'); } catch (e) { return; }
  if (!data) return;
  var MAGIC = 'mj' + Math.random().toString(36).slice(2);
  var sT = W.setTimeout.bind(W), cT = W.clearTimeout.bind(W);
  var AEL = EventTarget.prototype.addEventListener;
  var MO = W.MutationObserver;
  var dP = Object.defineProperty, gOPD = Object.getOwnPropertyDescriptor;
  var RA = Reflect.apply;

  var sheet = null, cssText = '';
  function addCss(css) {
    if (!css) return;
    cssText += css;
    try {
      if (!sheet) {
        sheet = new CSSStyleSheet();
        D.adoptedStyleSheets = D.adoptedStyleSheets.concat([sheet]);
      }
      sheet.replaceSync(cssText);
      if (D.adoptedStyleSheets.indexOf(sheet) < 0) D.adoptedStyleSheets = D.adoptedStyleSheets.concat([sheet]);
      return;
    } catch (e) {}
    try {
      var st = D.createElement('style');
      st.textContent = css;
      (D.head || D.documentElement).appendChild(st);
    } catch (e) {}
  }

  function rx(s, flags) {
    if (s === undefined || s === null || s === '') return null;
    var m = /^\/(.+)\/([gimsu]*)$/.exec(s);
    if (m) { try { return new RegExp(m[1], flags !== undefined ? flags : m[2]); } catch (e) { return /(?!)/; } }
    return new RegExp(String(s).replace(/[.*+?^${}()|[\]\\]/g, '\\$&'), flags || '');
  }
  function needle(s) {
    if (s === undefined || s === '' || s === '*') return function () { return true; };
    var neg = s.charAt(0) === '!';
    var r = rx(neg ? s.slice(1) : s);
    return function (t) { var hit = r.test(String(t)); return neg ? !hit : hit; };
  }
  function delayMatch(d) {
    if (d === undefined || d === '' || d === '*') return function () { return true; };
    var neg = d.charAt(0) === '!';
    var n = parseInt(neg ? d.slice(1) : d, 10);
    if (isNaN(n)) return function () { return true; };
    return function (v) { var hit = Number(v) === n; return neg ? !hit : hit; };
  }
  function ready(f) {
    if (D.readyState === 'loading') RA(AEL, D, ['DOMContentLoaded', f, { once: true }]);
    else f();
  }
  function watch(f) {
    var pending = false;
    var run = function () { pending = false; try { f(); } catch (e) {} };
    ready(run);
    try {
      new MO(function () { if (!pending) { pending = true; sT(run, 0); } }).observe(D, { childList: true, subtree: true, attributes: false });
    } catch (e) {}
  }
  function value(v) {
    switch (v) {
      case 'undefined': return undefined;
      case 'false': return false;
      case 'true': return true;
      case 'null': return null;
      case "''": case '': case 'emptyStr': return '';
      case 'noopFunc': return function () {};
      case 'trueFunc': return function () { return true; };
      case 'falseFunc': return function () { return false; };
      case 'emptyArr': case '[]': return [];
      case 'emptyObj': case '{}': return {};
      case 'noopCallbackFunc': return function () { return function () {}; };
      case 'throwFunc': return function () { throw new Error(MAGIC); };
      case 'yes': case 'no': case 'on': case 'off': return v;
    }
    if (/^-?\d+(\.\d+)?$/.test(v)) return Number(v);
    var q = /^'(.*)'$/.exec(v);
    if (q) return q[1];
    return value;
  }
  function chain(path, leaf) {
    var parts = String(path).split('.');
    (function step(owner, i) {
      if (owner === null || owner === undefined) return;
      var p = parts[i];
      if (i === parts.length - 1) { leaf(owner, p); return; }
      var v;
      try { v = owner[p]; } catch (e) { return; }
      if (v !== null && (typeof v === 'object' || typeof v === 'function')) { step(v, i + 1); return; }
      var cur = v;
      try {
        dP(owner, p, {
          configurable: true,
          get: function () { return cur; },
          set: function (n) { cur = n; if (n !== null && (typeof n === 'object' || typeof n === 'function')) step(n, i + 1); }
        });
      } catch (e) {}
    })(W, 0);
  }
  function abort() { throw new ReferenceError(MAGIC); }
  RA(AEL, W, ['error', function (e) { if (e && String(e.message).indexOf(MAGIC) >= 0) e.preventDefault(); }, true]);

  function fakeWindow() {
    var f = { closed: false, opener: null, close: function () { f.closed = true; }, focus: function () {}, blur: function () {}, postMessage: function () {},
      location: { href: '', replace: function () {}, assign: function () {} },
      document: { write: function () {}, writeln: function () {}, open: function () {}, close: function () {}, body: null } };
    return f;
  }

  function matchProps(spec) {
    if (spec === undefined || spec === '') return null;
    var conds = [];
    String(spec).split(/\s+/).forEach(function (tok) {
      if (!tok) return;
      var i = tok.indexOf(':');
      if (i > 0 && /^[a-z]+$/.test(tok.slice(0, i))) conds.push([tok.slice(0, i), needle(tok.slice(i + 1))]);
      else conds.push(['url', needle(tok)]);
    });
    return function (props) {
      for (var i = 0; i < conds.length; i++) {
        var k = conds[i][0];
        if (props[k] === undefined) continue;
        if (!conds[i][1](props[k])) return false;
      }
      return true;
    };
  }

  function storageSet(store, key, v) {
    try {
      var s = W[store];
      if (!s || !key) return;
      if (v === '$remove$') {
        var r = rx(key);
        for (var i = s.length - 1; i >= 0; i--) { var k = s.key(i); if (r.test(k)) s.removeItem(k); }
        return;
      }
      if (v === 'undefined') { s.removeItem(key); return; }
      var val = v === 'emptyArr' ? '[]' : v === 'emptyObj' ? '{}' : v === '$now$' ? String(Date.now()) : v === '$currentDate$' ? String(new Date()) : v;
      if (s.getItem(key) !== val) s.setItem(key, val);
    } catch (e) {}
  }

  function prune(obj, path) {
    var parts = path.split('.');
    (function walk(o, i) {
      if (o === null || typeof o !== 'object') return;
      var p = parts[i], last = i === parts.length - 1;
      if (p === '[]' || p === '*') {
        Object.keys(o).forEach(function (k) { if (last) delete o[k]; else walk(o[k], i + 1); });
        return;
      }
      if (!(p in o)) return;
      if (last) delete o[p]; else walk(o[p], i + 1);
    })(obj, 0);
  }
  function hasPath(obj, path) {
    var parts = path.split('.');
    return (function walk(o, i) {
      if (o === null || typeof o !== 'object') return false;
      var p = parts[i], last = i === parts.length - 1;
      if (p === '[]' || p === '*') return Object.keys(o).some(function (k) { return last || walk(o[k], i + 1); });
      if (!(p in o)) return false;
      return last || walk(o[p], i + 1);
    })(obj, 0);
  }

  var S = {
    'abort-on-property-read': function (path) {
      chain(path, function (o, p) { try { dP(o, p, { configurable: true, get: abort, set: function () {} }); } catch (e) {} });
    },
    'abort-on-property-write': function (path) {
      chain(path, function (o, p) { try { delete o[p]; } catch (e) {} try { dP(o, p, { configurable: true, set: abort }); } catch (e) {} });
    },
    'set-constant': function (path, v) {
      var val = value(v);
      if (val === value) return;
      chain(path, function (o, p) {
        try { dP(o, p, { configurable: true, get: function () { return val; }, set: function () {} }); } catch (e) {}
      });
    },
    'abort-current-script': function (path, ndl) {
      var r = ndl ? needle(ndl) : null;
      var me = D.currentScript;
      chain(path, function (o, p) {
        var desc = gOPD(o, p), v = o[p];
        var getter = desc && desc.get, setter = desc && desc.set;
        var check = function () {
          var s = D.currentScript;
          if (!(s instanceof HTMLScriptElement) || s === me) return;
          var t = s.src ? s.src : s.textContent;
          if (r && !r(t)) return;
          abort();
        };
        try {
          dP(o, p, {
            configurable: true,
            get: function () { check(); return getter ? getter.call(this) : v; },
            set: function (n) { check(); if (setter) setter.call(this, n); else v = n; }
          });
        } catch (e) {}
      });
    },
    'abort-on-stack-trace': function (path, ndl) {
      if (!ndl) return;
      var r = ndl === 'inlineScript' ? null : ndl === 'injectedScript' ? /<anonymous>/ : rx(ndl);
      var page = location.href.split('#')[0];
      chain(path, function (o, p) {
        var desc = gOPD(o, p), v = o[p];
        var getter = desc && desc.get, setter = desc && desc.set;
        var check = function () {
          var st = new Error().stack || '';
          if (r ? r.test(st) : st.indexOf(page) >= 0) abort();
        };
        try {
          dP(o, p, {
            configurable: true,
            get: function () { check(); return getter ? getter.call(this) : v; },
            set: function (n) { check(); if (setter) setter.call(this, n); else v = n; }
          });
        } catch (e) {}
      });
    },
    'addEventListener-defuser': function (type, handler) {
      var tm = needle(type), hm = needle(handler);
      EventTarget.prototype.addEventListener = new Proxy(EventTarget.prototype.addEventListener, {
        apply: function (f, t, a) {
          var h = '';
          try { h = String(a[1] && a[1].handleEvent ? a[1].handleEvent : a[1]); } catch (e) {}
          if (tm(String(a[0])) && hm(h)) return;
          return RA(f, t, a);
        }
      });
    },
    'no-setTimeout-if': function (ndl, delay) {
      var nm = needle(ndl), dm = delayMatch(delay);
      W.setTimeout = new Proxy(W.setTimeout, {
        apply: function (f, t, a) {
          var code = String(a[0]);
          if (nm(code) && dm(a[1])) a = [function () {}, a[1]];
          return RA(f, t, a);
        }
      });
    },
    'no-setInterval-if': function (ndl, delay) {
      var nm = needle(ndl), dm = delayMatch(delay);
      W.setInterval = new Proxy(W.setInterval, {
        apply: function (f, t, a) {
          var code = String(a[0]);
          if (nm(code) && dm(a[1])) a = [function () {}, a[1]];
          return RA(f, t, a);
        }
      });
    },
    'nano-setInterval-booster': function (ndl, delay, boost) {
      var nm = needle(ndl), d = delay ? parseInt(delay, 10) : 1000, b = boost ? parseFloat(boost) : 0.05;
      if (isNaN(b) || b < 0.001 || b > 50) b = 0.05;
      W.setInterval = new Proxy(W.setInterval, {
        apply: function (f, t, a) {
          if ((isNaN(d) || Number(a[1]) === d) && nm(String(a[0]))) a = [a[0], a[1] * b].concat(Array.prototype.slice.call(a, 2));
          return RA(f, t, a);
        }
      });
    },
    'nano-setTimeout-booster': function (ndl, delay, boost) {
      var nm = needle(ndl), d = delay ? parseInt(delay, 10) : 1000, b = boost ? parseFloat(boost) : 0.05;
      if (isNaN(b) || b < 0.001 || b > 50) b = 0.05;
      W.setTimeout = new Proxy(W.setTimeout, {
        apply: function (f, t, a) {
          if ((isNaN(d) || Number(a[1]) === d) && nm(String(a[0]))) a = [a[0], a[1] * b].concat(Array.prototype.slice.call(a, 2));
          return RA(f, t, a);
        }
      });
    },
    'no-window-open-if': function (ndl) {
      var nm = needle(ndl);
      W.open = new Proxy(W.open, {
        apply: function (f, t, a) {
          if (!nm(String(a[0] || ''))) return RA(f, t, a);
          return fakeWindow();
        }
      });
    },
    'href-sanitizer': function (sel, source) {
      if (!sel) return;
      watch(function () {
        var els = D.querySelectorAll(sel);
        for (var i = 0; i < els.length; i++) {
          var a = els[i], h = a.getAttribute('href'), t = null;
          if (!h) continue;
          if (!source || source === 'text') t = a.textContent.trim();
          else if (source.charAt(0) === '[') t = a.getAttribute(source.slice(1, -1));
          else if (source.charAt(0) === '?') { try { t = new URL(h, location.href).searchParams.get(source.slice(1)); } catch (e) {} }
          if (t && /^https?:\/\//.test(t) && t !== h) a.setAttribute('href', t);
        }
      });
    },
    'set-local-storage-item': function (k, v) { storageSet('localStorage', k, v); },
    'set-session-storage-item': function (k, v) { storageSet('sessionStorage', k, v); },
    'no-xhr-if': function (spec) {
      var m = matchProps(spec);
      if (!m) return;
      var marks = new WeakMap();
      var XP = XMLHttpRequest.prototype, open = XP.open, send = XP.send;
      XP.open = function (method, url) {
        try { marks.set(this, m({ method: String(method), url: String(url) })); } catch (e) {}
        return RA(open, this, arguments);
      };
      XP.send = function () {
        if (!marks.get(this)) return RA(send, this, arguments);
        var x = this;
        try {
          dP(x, 'readyState', { value: 4, configurable: true });
          dP(x, 'status', { value: 200, configurable: true });
          dP(x, 'statusText', { value: 'OK', configurable: true });
          dP(x, 'response', { value: x.responseType === 'json' ? {} : '', configurable: true });
          dP(x, 'responseText', { value: '', configurable: true });
        } catch (e) {}
        sT(function () {
          ['readystatechange', 'load', 'loadend'].forEach(function (n) { try { x.dispatchEvent(new Event(n)); } catch (e) {} });
        }, 1);
      };
    },
    'no-fetch-if': function (spec, body) {
      var m = matchProps(spec);
      if (!m || !W.fetch) return;
      var text = body === 'emptyObj' ? '{}' : body === 'emptyArr' ? '[]' : '';
      W.fetch = new Proxy(W.fetch, {
        apply: function (f, t, a) {
          var url = '', method = 'GET';
          try {
            if (a[0] instanceof Request) { url = a[0].url; method = a[0].method; } else url = String(a[0]);
            if (a[1] && a[1].method) method = String(a[1].method);
          } catch (e) {}
          if (m({ url: url, method: method })) return Promise.resolve(new Response(text, { status: 200, statusText: 'OK' }));
          return RA(f, t, a);
        }
      });
    },
    'remove-node-text': function (name, ndl) {
      if (!name || !ndl) return;
      var nn = name.toUpperCase(), r = rx(ndl);
      var mo = new MO(function (ms) {
        for (var i = 0; i < ms.length; i++) {
          var added = ms[i].addedNodes;
          for (var j = 0; j < added.length; j++) {
            var n = added[j];
            if (n.nodeName === nn && r.test(n.textContent)) n.textContent = '';
          }
        }
      });
      mo.observe(D, { childList: true, subtree: true });
      RA(AEL, W, ['load', function () { sT(function () { mo.disconnect(); }, 5000); }, { once: true }]);
    },
    'replace-node-text': function (name, pattern, repl) {
      if (!name || !pattern) return;
      var nn = name.toUpperCase(), r = rx(pattern), rep = repl === undefined ? '' : repl;
      var mo = new MO(function (ms) {
        for (var i = 0; i < ms.length; i++) {
          var added = ms[i].addedNodes;
          for (var j = 0; j < added.length; j++) {
            var n = added[j];
            if (n.nodeName === nn && r.test(n.textContent)) n.textContent = n.textContent.replace(r, rep);
          }
        }
      });
      mo.observe(D, { childList: true, subtree: true });
      RA(AEL, W, ['load', function () { sT(function () { mo.disconnect(); }, 5000); }, { once: true }]);
    },
    'remove-cookie': function (ndl) {
      var r = ndl ? rx(ndl) : null;
      var run = function () {
        String(D.cookie).split(';').forEach(function (c) {
          var k = c.split('=')[0].trim();
          if (!k || r && !r.test(k)) return;
          var ex = '=; expires=Thu, 01 Jan 1970 00:00:00 GMT';
          var host = location.hostname.split('.');
          D.cookie = k + ex + '; path=/';
          for (var i = 0; i < host.length - 1; i++) {
            var dom = host.slice(i).join('.');
            D.cookie = k + ex + '; path=/; domain=' + dom;
            D.cookie = k + ex + '; path=/; domain=.' + dom;
          }
        });
      };
      run();
      ready(run);
      RA(AEL, W, ['beforeunload', run]);
    },
    'set-cookie': function (name, v, path) {
      if (!name || v === undefined) return;
      try {
        if (String(D.cookie).split(';').some(function (c) { return c.trim() === name + '=' + v; })) return;
        D.cookie = encodeURIComponent(name) + '=' + encodeURIComponent(v) + '; path=' + (path && path !== 'none' ? path : '/');
      } catch (e) {}
    },
    'nowebrtc': function () {
      var stub = function () {
        return { close: function () {}, createDataChannel: function () {}, createOffer: function () { return Promise.reject(new Error(MAGIC)); },
          setLocalDescription: function () { return Promise.resolve(); }, addEventListener: function () {}, removeEventListener: function () {} };
      };
      ['RTCPeerConnection', 'webkitRTCPeerConnection'].forEach(function (k) { if (W[k]) { try { W[k] = stub; } catch (e) {} } });
    },
    'remove-attr': function (attrs, sel) {
      if (!attrs) return;
      var list = attrs.split(/\s*\|\s*/);
      var selector = sel || list.map(function (a) { return '[' + a + ']'; }).join(',');
      watch(function () {
        var els = D.querySelectorAll(selector);
        for (var i = 0; i < els.length; i++) list.forEach(function (a) { els[i].removeAttribute(a); });
      });
    },
    'remove-class': function (classes, sel) {
      if (!classes) return;
      var list = classes.split(/\s*\|\s*/);
      var selector = sel || list.map(function (c) { return '.' + c; }).join(',');
      watch(function () {
        var els = D.querySelectorAll(selector);
        for (var i = 0; i < els.length; i++) list.forEach(function (c) { els[i].classList.remove(c); });
      });
    },
    'set-attr': function (sel, attr, v) {
      if (!sel || !attr) return;
      watch(function () {
        var els = D.querySelectorAll(sel);
        for (var i = 0; i < els.length; i++) {
          var val = v === undefined ? '' : v;
          if (/^\[.+\]$/.test(val)) val = els[i].getAttribute(val.slice(1, -1)) || '';
          if (els[i].getAttribute(attr) !== val) els[i].setAttribute(attr, val);
        }
      });
    },
    'noeval': function () {
      W.eval = new Proxy(W.eval, { apply: function () {} });
    },
    'noeval-if': function (ndl) {
      var nm = needle(ndl);
      W.eval = new Proxy(W.eval, { apply: function (f, t, a) { if (nm(String(a[0]))) return; return RA(f, t, a); } });
    },
    'json-prune': function (paths, needs) {
      if (!paths) return;
      var pr = String(paths).split(/\s+/).filter(Boolean);
      var nd = needs ? String(needs).split(/\s+/).filter(Boolean) : [];
      var fix = function (o) {
        try {
          if (nd.length && !nd.every(function (p) { return hasPath(o, p); })) return o;
          pr.forEach(function (p) { prune(o, p); });
        } catch (e) {}
        return o;
      };
      JSON.parse = new Proxy(JSON.parse, { apply: function (f, t, a) { return fix(RA(f, t, a)); } });
      if (W.Response) {
        Response.prototype.json = new Proxy(Response.prototype.json, { apply: function (f, t, a) { return RA(f, t, a).then(fix); } });
      }
    },
    'popads-dummy': function () {
      ['PopAds', 'popns'].forEach(function (k) {
        try { delete W[k]; dP(W, k, { configurable: false, get: function () { return {}; }, set: function () {} }); } catch (e) {}
      });
    },
    'fuckadblock-defuser': function () {
      var F = function () {};
      F.prototype = {
        check: function () { return this; }, clearEvent: function () { return this; }, emitEvent: function () { return this; },
        on: function (detected, fn) { if (!detected && typeof fn === 'function') sT(fn, 1); return this; },
        onDetected: function () { return this; }, onNotDetected: function (fn) { if (typeof fn === 'function') sT(fn, 1); return this; },
        setOption: function () { return this; }, options: { set: function () { return this; }, get: function () { return this; } }
      };
      ['FuckAdBlock', 'BlockAdBlock'].forEach(function (k) { try { W[k] = F; } catch (e) {} });
      ['fuckAdBlock', 'blockAdBlock'].forEach(function (k) { try { W[k] = new F(); } catch (e) {} });
    },
    'refresh-defuser': function () {
      ready(function () {
        var m = D.querySelectorAll('meta[http-equiv="refresh" i]');
        for (var i = 0; i < m.length; i++) m[i].remove();
      });
    }
  };

  if (data.s) {
    for (var i = 0; i < data.s.length; i++) {
      var c = data.s[i], f = S[c[0]];
      if (f) { try { f.apply(null, c.slice(1)); } catch (e) {} }
    }
  }
  if (data.c) addCss(data.c);

  if (data.g) {
    var seen = Object.create(null), queue = [], timer = 0;
    var flush = function () {
      timer = 0;
      if (!queue.length) return;
      var names = queue.join(' ');
      queue = [];
      try { addCss(bridge.gen(K, location.hostname, names)); } catch (e) {}
    };
    var add = function (k) { if (!seen[k]) { seen[k] = 1; queue.push(k); } };
    var collect = function (el) {
      if (el.nodeType !== 1) return;
      var id = el.id;
      if (id && typeof id === 'string') add('#' + id);
      var cl = el.classList;
      if (cl) for (var i = 0; i < cl.length; i++) add('.' + cl[i]);
    };
    var scan = function (root) {
      collect(root);
      if (!root.querySelectorAll) return;
      var all = root.querySelectorAll('[id],[class]');
      for (var i = 0; i < all.length; i++) collect(all[i]);
    };
    var schedule = function () { if (!timer && queue.length) timer = sT(flush, queue.length > 300 ? 0 : 30); };
    try {
      new MO(function (ms) {
        for (var i = 0; i < ms.length; i++) {
          var m = ms[i];
          if (m.type === 'attributes') { collect(m.target); continue; }
          for (var j = 0; j < m.addedNodes.length; j++) if (m.addedNodes[j].nodeType === 1) scan(m.addedNodes[j]);
        }
        schedule();
      }).observe(D, { childList: true, subtree: true, attributes: true, attributeFilter: ['class', 'id'] });
    } catch (e) {}
    ready(function () { if (D.documentElement) scan(D.documentElement); flush(); });
  }

  if (data.t) {
    RA(AEL, W, ['click', function (e) {
      if (!e.isTrusted) return;
      try {
        var el = e.target, a = null;
        while (el && el !== D) { if (el.tagName === 'A' && el.href) { a = el; break; } el = el.parentNode; }
        bridge.tap(K, a ? String(a.href) : '');
      } catch (x) {}
    }, true]);
  }
})();
