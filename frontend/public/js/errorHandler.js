/**
 * 全局错误处理与浏览器兼容性检测
 * 在 index.html 加载时执行，用于捕获应用初始化阶段的错误
 */

(function () {
  "use strict";

  // ========== 浏览器兼容性检测 ==========
  (function checkBrowserCompatibility() {
    var unsupportedFeatures = [];

    // 检测关键API是否支持
    if (!window.Promise) {
      unsupportedFeatures.push("Promise (ES6)");
    }
    if (!Array.prototype.map) {
      unsupportedFeatures.push("Array.map");
    }
    if (!Object.keys) {
      unsupportedFeatures.push("Object.keys");
    }
    if (!String.prototype.trim) {
      unsupportedFeatures.push("String.trim");
    }
    if (!document.querySelectorAll) {
      unsupportedFeatures.push("querySelectorAll");
    }
    if (!window.fetch && !window.XMLHttpRequest) {
      unsupportedFeatures.push("Fetch/XMLHttpRequest");
    }

    // 检测CSS支持
    var testDiv = document.createElement("div");
    if (
      !(
        "flex" in testDiv.style ||
        "WebkitFlex" in testDiv.style ||
        "msFlex" in testDiv.style
      )
    ) {
      unsupportedFeatures.push("Flexbox");
    }

    // 如果不支持关键特性，显示错误
    if (unsupportedFeatures.length > 0) {
      hideLoading();
      showError(
        "浏览器不兼容",
        "您的浏览器版本过低，不支持以下现代Web标准：<br><br>" +
          "<strong>" +
          unsupportedFeatures.join(", ") +
          "</strong><br><br>" +
          "请升级到以下浏览器之一：" +
          "<ul>" +
          "<li>Chrome 80+</li>" +
          "<li>Firefox 75+</li>" +
          "<li>Edge 80+</li>" +
          "<li>Safari 13+</li>" +
          "</ul>",
      );

      // 阻止后续脚本执行
      var appScript = document.querySelector('script[type="module"]');
      if (appScript) {
        appScript.remove();
      }
    }
  })();

  // ========== 全局错误捕获 ==========

  // 保存原始的 console.error
  var originalConsoleError = console.error;

  // 拦截 console.error，显性展示错误
  console.error = function () {
    var args = Array.prototype.slice.call(arguments);
    var errorMsg = "";

    // 提取错误信息
    for (var i = 0; i < args.length; i++) {
      var arg = args[i];
      if (typeof arg === "string") {
        errorMsg += arg + " ";
      } else if (arg instanceof Error) {
        errorMsg += arg.message + " ";
      } else if (arg && typeof arg === "object") {
        try {
          errorMsg += JSON.stringify(arg) + " ";
        } catch {
          errorMsg += String(arg) + " ";
        }
      } else {
        errorMsg += String(arg) + " ";
      }
    }

    // 过滤 ResizeObserver 循环警告（Element Plus 内部触发，不影响功能）
    if (errorMsg.indexOf("ResizeObserver") !== -1) {
      originalConsoleError.apply(console, arguments);
      return;
    }

    // 调用原始 console.error
    originalConsoleError.apply(console, arguments);

    // 显性展示错误（仅在包含错误关键词时显示）
    if (errorMsg.match(/error|failed|exception|aborted|timeout/i)) {
      var errorObj = null;
      for (var j = 0; j < args.length; j++) {
        if (args[j] instanceof Error) {
          errorObj = args[j];
          break;
        }
      }
      showError("系统异常", errorMsg.trim(), errorObj);
    }
  };

  // 全局运行时错误捕获
  window.onerror = function (msg, url, lineNo, columnNo, error) {
    if (msg && msg.indexOf("ResizeObserver") !== -1) {
      console.log("[Filtered by onerror] ResizeObserver warning:", msg);
      return true; // 返回 true 表示已处理，阻止默认行为
    }
    showError("JavaScript运行时错误", msg, error);
    return false;
  };

  // 未处理的Promise错误捕获
  window.addEventListener("unhandledrejection", function (event) {
    var reason = event.reason;
    var message = reason && reason.message ? reason.message : String(reason);
    showError("未处理的Promise错误", message, reason);
    event.preventDefault();
  });

  // 错误展示去重标志
  var errorShown = false;

  // Vue3 是否已加载完成的标志
  var isVue3Loaded = false;

  /**
   * 显示错误提示
   */
  // eslint-disable-next-line @typescript-eslint/no-unused-vars
  function showError(title, message, detail) {
    // 防止重复显示
    if (errorShown || document.querySelector(".error-overlay") || isVue3Loaded) return;
    errorShown = true;

    hideLoading();

    var errorOverlay = document.createElement("div");
    errorOverlay.className = "error-overlay";

    // var detailHtml = '';
    // if (detail && detail.stack) {
    //   detailHtml = '<div class="error-detail">' + escapeHtml(detail.stack) + '</div>';
    // }

    errorOverlay.innerHTML =
      '<div class="error-box">' +
      '<div class="error-header">' +
      escapeHtml(title) +
      "</div>" +
      '<div class="error-content">' +
      '<div class="error-message">' +
      message +
      "</div>" +
      // detailHtml +
      "请尝试<b> 刷新页面</b> 或 <b>联系管理员</b>" +
      "</div>" +
      '<div class="error-actions">' +
      '<button class="error-btn secondary" onclick="location.reload()">刷新页面</button>' +
      '<button class="error-btn" onclick="this.closest(\'.error-overlay\').remove()">关闭</button>' +
      "</div>" +
      "</div>";

    document.body.appendChild(errorOverlay);
  }

  /**
   * HTML转义，防止XSS攻击
   */
  function escapeHtml(text) {
    if (!text) return "";
    var div = document.createElement("div");
    div.textContent = text;
    return div.innerHTML;
  }

  /**
   * 隐藏加载动画
   */
  function hideLoading() {
    var loadingMask = document.getElementById("loading-mask");
    if (loadingMask) {
      loadingMask.style.display = "none";
    }
  }

  /**
   * 标记 Vue3 已加载完成，此后不再显示errorHandler.js中的错误窗口
   */
  window.markVue3Loaded = function() {
    isVue3Loaded = true;
  };
})();
