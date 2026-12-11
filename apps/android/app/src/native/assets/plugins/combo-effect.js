/*
 * 官方示例插件：连续答对 3 题的彩带 + 音效。
 *
 * 依赖原生桥：window.ShirohaBridge.playSound('success')。
 * 只监听原生广播的判定结果（选项是 Compose 原生控件，DOM 里看不到点击）。
 */
(function () {
  if (!window.ShirohaBridge || !window.ShirohaPlugin) return;

  var streak = 0;

  function burst() {
    var layer = document.createElement('div');
    layer.setAttribute('data-shiroha-combo', '1');
    layer.className = 'combo-layer';
    var colors = ['#7C9CFF', '#FFD166', '#06D6A0', '#EF476F', '#B388FF'];
    for (var i = 0; i < 28; i++) {
      var bit = document.createElement('i');
      bit.className = 'combo-bit';
      bit.style.left = (Math.random() * 100) + '%';
      bit.style.background = colors[i % colors.length];
      bit.style.animationDelay = (Math.random() * 0.5) + 's';
      bit.style.animationDuration = (1.2 + Math.random() * 0.9) + 's';
      layer.appendChild(bit);
    }
    document.body.appendChild(layer);
    setTimeout(function () {
      try { document.body.removeChild(layer); } catch (e) {}
    }, 2600);
  }

  window.ShirohaPlugin.onAnswer(function (correct) {
    if (!correct) { streak = 0; return; }
    streak += 1;
    if (streak >= 3) {
      streak = 0;
      burst();
      try { window.ShirohaBridge.playSound('success'); } catch (e) {}
    }
  });
})();
