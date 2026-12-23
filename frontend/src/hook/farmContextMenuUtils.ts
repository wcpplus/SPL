/**
 * 显示自定义右键菜单
 * 功能：在鼠标位置显示菜单，鼠标移出菜单区域即自动隐藏，点击菜单项执行回调后隐藏。
 *
 * @param menus 菜单配置数组
 * @param event 原始鼠标事件 (MouseEvent)，用于获取坐标
 */
function showContextMenu(
  menus: Array<{
    title?: string;
    type?: "divider"; // 可选：分割线
    handle?: () => void; // 可选：点击回调
  }>,
  event: MouseEvent,
) {
  // 1. 清理：如果页面上已存在菜单，先移除（防止重复打开）
  const existingMenu = document.querySelector(".dynamic-context-menu-root");
  if (existingMenu) {
    existingMenu.remove();
  }

  // 2. 动态注入样式 (如果尚未存在)
  if (!document.getElementById("dynamic-context-menu-style")) {
    const styleEl = document.createElement("style");
    styleEl.id = "dynamic-context-menu-style";
    styleEl.textContent = `
      .dynamic-context-menu-root {
        position: fixed;
        z-index: 99999;
        min-width: 140px;
        background: #ffffff;
        box-shadow: 0 4px 16px rgba(0, 0, 0, 0.12), 0 1px 3px rgba(0, 0, 0, 0.08);
        border-radius: 6px;
        padding: 6px 0;
        font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, "Helvetica Neue", Arial, sans-serif;
        font-size: 14px;
        color: #333;
        border: 1px solid #e4e7ed;
        animation: ctx-fade-in 0.15s ease-out;
        user-select: none;
      }
      .ctx-menu-item {
        padding: 8px 16px;
        cursor: pointer;
        transition: all 0.2s;
        display: flex;
        align-items: center;
        justify-content: space-between;
      }
      .ctx-menu-item:hover {
        background-color: #f5f7fa;
        color: #409eff; /* 默认高亮色，可随主题变 */
      }
      .ctx-menu-divider {
        height: 1px;
        background-color: #ebeef5;
        margin: 6px 0;
      }
      @keyframes ctx-fade-in {
        from { opacity: 0; transform: scale(0.95); }
        to { opacity: 1; transform: scale(1); }
      }
    `;
    document.head.appendChild(styleEl);
  }

  // 3. 创建菜单 DOM
  const menuEl = document.createElement("div");
  menuEl.className = "dynamic-context-menu-root";

  // 填充菜单内容
  menus.forEach((item) => {
    if (item.type === "divider") {
      const divider = document.createElement("div");
      divider.className = "ctx-menu-divider";
      menuEl.appendChild(divider);
      return;
    }

    const itemEl = document.createElement("div");
    itemEl.className = "ctx-menu-item";
    itemEl.textContent = item.title || "";

    // 点击处理
    if (item.handle) {
      itemEl.addEventListener("click", (e) => {
        e.stopPropagation(); // 阻止冒泡
        item.handle!(); // 执行回调
        cleanup(); // 执行后关闭
      });
    }
    menuEl.appendChild(itemEl);
  });

  // 如果没有菜单项，不显示
  if (menuEl.children.length === 0) return;

  // 4. 计算位置 (智能防溢出)
  const { clientX, clientY } = event;
  const menuWidth = 160; // 预估宽度
  const menuHeight = Math.min(
    menuEl.children.length * 45 + 12,
    window.innerHeight - 40,
  ); // 预估高度

  let left = clientX;
  let top = clientY;

  // 如果靠右超出屏幕，向左偏移
  if (clientX + menuWidth > window.innerWidth) {
    left = clientX - menuWidth;
  }
  // 如果靠下超出屏幕，向上偏移
  if (clientY + menuHeight > window.innerHeight) {
    top = clientY - menuHeight;
  }

  // 确保不超出左边界和上边界
  if (left < 10) left = 10;
  if (top < 10) top = 10;

  menuEl.style.left = `${left}px`;
  menuEl.style.top = `${top}px`;

  // 5. 添加到页面
  document.body.appendChild(menuEl);

  // 6. 定义清理函数 (移除菜单和全局监听)
  const cleanup = () => {
    if (menuEl && menuEl.parentNode) {
      menuEl.remove();
    }
    document.removeEventListener("click", globalClickHandler);
    document.removeEventListener("contextmenu", globalContextHandler);
    document.removeEventListener("scroll", scrollHandler, true);
  };

  // 7. 核心逻辑：鼠标移出菜单即隐藏
  menuEl.addEventListener("mouseleave", () => {
    // 稍微延迟一点，避免鼠标快速滑动经过边缘时的误触，也可不加延迟
    setTimeout(() => {
      // 再次检查鼠标是否真的不在菜单上了 (双重保险)
      if (!menuEl.matches(":hover")) {
        cleanup();
      }
    }, 50);
  });

  // 额外保护：点击页面其他地方也关闭
  const globalClickHandler = (e: MouseEvent) => {
    // 如果点击的不是菜单本身，则关闭
    if (!menuEl.contains(e.target as Node)) {
      cleanup();
    }
  };

  // eslint-disable-next-line @typescript-eslint/no-unused-vars
  const globalContextHandler = (e: MouseEvent) => {
    // 再次右键时关闭旧菜单
    cleanup();
  };

  // 滚动页面时关闭 (防止菜单位置错位)
  const scrollHandler = () => {
    cleanup();
  };

  // 注册全局监听 (使用微任务确保在下一帧执行，避免与当前点击冲突)
  requestAnimationFrame(() => {
    document.addEventListener("click", globalClickHandler);
    document.addEventListener("contextmenu", globalContextHandler);
    document.addEventListener("scroll", scrollHandler, true);
  });
}
export default { showContextMenu };
