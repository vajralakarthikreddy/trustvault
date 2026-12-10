/* TrustVault UI helpers. Loaded as a file because the Content-Security-Policy forbids inline script.
   Nothing here is security logic: the server decides every permission. */
(function () {
  'use strict';

  // Ask before destructive actions (revoke, delete): <form data-confirm="...">
  document.addEventListener('submit', function (event) {
    var form = event.target;
    if (form && form.hasAttribute && form.hasAttribute('data-confirm')) {
      if (!window.confirm(form.getAttribute('data-confirm'))) {
        event.preventDefault();
      }
    }
  });

  // Show the chosen file's name and size on the upload page.
  var inputs = document.querySelectorAll('input[type=file][data-chosen]');
  Array.prototype.forEach.call(inputs, function (input) {
    input.addEventListener('change', function () {
      var target = document.getElementById(input.getAttribute('data-chosen'));
      if (!target) { return; }
      if (input.files && input.files.length) {
        var file = input.files[0];
        var kb = Math.max(1, Math.round(file.size / 1024));
        target.textContent = file.name + ' · ' + (kb >= 1024 ? (kb / 1024).toFixed(1) + ' MB' : kb + ' KB');
      } else {
        target.textContent = 'No file chosen';
      }
    });
  });

  // Mobile: open / close the sidebar.
  var toggle = document.querySelector('[data-sidebar-toggle]');
  if (toggle) {
    toggle.addEventListener('click', function () {
      document.body.classList.toggle('tv-sidebar-open');
    });
  }
})();
