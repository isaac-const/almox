// Comportamentos mínimos (a política de segurança do site não permite scripts inline).
(function () {
  // Filtros que se aplicam ao mudar: <select data-autosubmit> e <input data-autosubmit="delay">
  document.querySelectorAll('[data-autosubmit]').forEach(function (el) {
    var form = el.closest('form');
    if (!form) return;
    var timer;
    var submit = function () { form.requestSubmit(); };
    if (el.tagName === 'INPUT' && el.type === 'search') {
      el.addEventListener('input', function () { clearTimeout(timer); timer = setTimeout(submit, 350); });
    } else {
      el.addEventListener('change', submit);
    }
  });

  // Confirmação antes de ações destrutivas: <button data-confirm="texto">
  document.addEventListener('click', function (e) {
    var b = e.target.closest('[data-confirm]');
    if (b && !window.confirm(b.getAttribute('data-confirm'))) { e.preventDefault(); }
  });

  // Abas de formulário (Entrada / Saída / Transferência / Ajuste)
  document.querySelectorAll('[data-tabs]').forEach(function (root) {
    var tabs = root.querySelectorAll('[data-tab]');
    var panels = root.querySelectorAll('[data-panel]');
    function show(name) {
      tabs.forEach(function (t) { t.classList.toggle('on', t.dataset.tab === name); t.setAttribute('aria-selected', t.dataset.tab === name); });
      panels.forEach(function (p) { p.hidden = p.dataset.panel !== name; });
    }
    tabs.forEach(function (t) { t.addEventListener('click', function () { show(t.dataset.tab); }); });
    show(root.dataset.tabs || tabs[0].dataset.tab);
  });

  // Tabelas ordenáveis: <table data-sortable>. O título da coluna vira um botão (funciona com teclado).
  var collator = new Intl.Collator('pt-BR', { numeric: true, sensitivity: 'base' });
  function cellValue(cell) {
    var t = (cell.dataset.v || cell.textContent).replace(/\s+/g, ' ').trim();
    var m = t.match(/^(\d{2})\/(\d{2})\/(\d{4})(?: (\d{2}):(\d{2}))?/);
    if (m) { return Date.UTC(+m[3], +m[2] - 1, +m[1], +(m[4] || 0), +(m[5] || 0)); }
    m = t.match(/^(\d{2})\/(\d{2})$/);
    if (m) { return +m[2] * 100 + +m[1]; }
    m = t.match(/^([-+\u2212])?\s*(?:R\$\s*)?(\d[\d.]*(?:,\d+)?)(?:\s|$)/);
    if (m) { var n = parseFloat(m[2].replace(/\./g, '').replace(',', '.')); return (m[1] === '-' || m[1] === '\u2212') ? -n : n; }
    return t.toLowerCase();
  }
  document.querySelectorAll('table[data-sortable]').forEach(function (table) {
    var heads = Array.prototype.slice.call(table.tHead.rows[0].cells);
    heads.forEach(function (th, col) {
      var btn = document.createElement('button');
      btn.type = 'button'; btn.className = 'sortbtn';
      while (th.firstChild) { btn.appendChild(th.firstChild); }
      th.appendChild(btn);
      th.setAttribute('aria-sort', 'none');
      btn.addEventListener('click', function () {
        var asc = th.getAttribute('aria-sort') !== 'ascending';
        heads.forEach(function (h) { h.setAttribute('aria-sort', 'none'); });
        th.setAttribute('aria-sort', asc ? 'ascending' : 'descending');
        var body = table.tBodies[0];
        var rows = Array.prototype.slice.call(body.rows).filter(function (r) { return r.cells.length === heads.length; });
        rows.sort(function (a, b) {
          var x = cellValue(a.cells[col]), y = cellValue(b.cells[col]);
          var c = (typeof x === 'number' && typeof y === 'number') ? x - y : collator.compare(String(x), String(y));
          return asc ? c : -c;
        });
        rows.forEach(function (r) { body.appendChild(r); });
      });
    });
  });

  // Mensagens somem sozinhas depois de um tempo
  document.querySelectorAll('.flash.ok').forEach(function (f) { setTimeout(function () { f.classList.add('gone'); }, 5000); });
})();
