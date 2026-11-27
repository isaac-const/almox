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

  // Mensagens somem sozinhas depois de um tempo
  document.querySelectorAll('.flash.ok').forEach(function (f) { setTimeout(function () { f.classList.add('gone'); }, 5000); });
})();
