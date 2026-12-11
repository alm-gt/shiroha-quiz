/*
 * 官方示例插件：单题耗时统计。
 *
 * 页面就绪时开始计时；用户交卷（原生判定后广播 / 或页面内点击）时把真实耗时上报给原生，
 * 原生写入 Room 的 review_log.durationMs，供 FSRS 参数校准使用。
 * 每题只上报一次，避免重复点击覆盖。
 */
(function () {
  if (!window.ShirohaBridge || !window.ShirohaPlugin) return;

  var startedAt = Date.now();
  var reported = false;

  function report() {
    if (reported) return;
    var payload = {};
    try { payload = JSON.parse(window.ShirohaBridge.getQuestionData() || '{}'); } catch (e) {}
    if (!payload || !payload.question) return;
    reported = true;
    var elapsed = Date.now() - startedAt;
    if (elapsed < 300) return; // 刚加载就切题的不算样本
    try { window.ShirohaBridge.reportDuration(elapsed); } catch (e) {}
  }

  window.ShirohaPlugin.onAnswer(function () { report(); });
  document.addEventListener('click', function () { report(); }, true);
})();
