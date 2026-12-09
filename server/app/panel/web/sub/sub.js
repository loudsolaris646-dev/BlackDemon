(function () {
  var el = document.getElementById('qr');
  if (el && window.QRCode) new QRCode(el, {text: el.dataset.url, width: 190, height: 190});
})();
