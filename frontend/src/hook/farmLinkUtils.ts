// src/utils/farmLinkUtils.ts
import { h, ref, defineComponent } from 'vue';
import { ElDialog, ElLink, ElButton } from 'element-plus';
import { createApp } from 'vue';

export const farmLinkUtils = {
  open(url: string): void {
    // URL 校验
    try {
      new URL(url);
    } catch (e) {
      console.error('Invalid URL:', url, e);
      return;
    }

    // ✅ 定义一个临时组件，内部管理状态
    const DialogComponent = defineComponent({
      setup() {
        const visible = ref(true);

        const handleClose = () => {
          visible.value = false;
        };

        const handleCurrentPage = () => {
          handleClose();
          window.location.href = url;
        };

        const handleNewWindow = () => {
          handleClose();
          window.open(url, '_blank', 'noopener,noreferrer');
        };

        return () =>
          h(
            ElDialog,
            {
              modelValue: visible.value,
              'onUpdate:modelValue': (val: boolean) => {
                visible.value = val;
              },
              width: '420px',
              showClose: false,
              customClass: 'farm-link-dialog',
              lockScroll: true,
              closeOnClickModal: true,
              closeOnPressEscape: true,
              onClose: () => {
                // 对话框完全关闭后销毁
                app.unmount();
                container.remove();
              },
            },
            {
              default: () =>
                h('div', { style: { padding: '0px' } }, [
                  h('div', { style: { fontSize: '14px', color: '#606266', marginBottom: '8px' } }, '即将跳转到：'),
                  h(
                    ElLink,
                    {
                      type: 'primary',
                      disabled: true,
                      style: {
                        display: 'block',
                        fontSize: '13px',
                        wordBreak: 'break-all',
                        color: '#409EFF',
                        cursor: 'default',
                      },
                    },
                    { default: () => url }
                  ),
                  h(
                    'div',
                    {
                      style: {
                        marginTop: '16px',
                        display: 'flex',
                        justifyContent: 'flex-end',
                        gap: '2px',
                      },
                    },
                    [
                      h(
                        ElButton,
                        { size: 'default', onClick: handleClose },
                        { default: () => '取消' }
                      ),
                      h(
                        ElButton,
                        { size: 'default', type: 'primary', onClick: handleCurrentPage },
                        { default: () => '当前页' }
                      ),
                      h(
                        ElButton,
                        { size: 'default', type: 'primary', onClick: handleNewWindow },
                        { default: () => '新窗口' }
                      ),
                    ]
                  ),
                ]),
            }
          );
      },
    });

    // 挂载
    const container = document.createElement('div');
    document.body.appendChild(container);
    const app = createApp(DialogComponent);
    app.mount(container);
  },
};

/**
 * 从包含 HTML 的字符串中提取带特定路径的链接（如 /knowview/{id}），返回 {title,id} 数组
 */
export function findLink(text: string, model: 'know' | 'fqa') {
  if (!text) return [] as Array<{ title: string; id: string }>;

  const links: Array<{ title: string; id: string }> = [];
  const models = {
    know: /\/knowview\//,
    fqa: /\/fqa\/view\//,
  } as const;

  const targetRegex = models[model];
  if (!targetRegex) return links;

  try {
    const parser = new DOMParser();
    const doc = parser.parseFromString(text, 'text/html');
    const anchors = Array.from(doc.querySelectorAll('a'));
    anchors.forEach((anchor) => {
      const href = anchor.getAttribute('href');
      if (href && targetRegex.test(href)) {
        const idMatch = href.match(/([a-f0-9\-]+)(?=$|\?|#)/i);
        const id = idMatch ? idMatch[0] : '';
        const title = anchor.textContent?.trim() || '';
        if (id && title) {
          links.push({ title, id });
        }
      }
    });
    if (links.length > 0) return links;
  } catch (err) {
    // DOMParser not available or failed; fallback to regex
    console.warn('DOMParser 解析失败，使用正则回退：', err);
  }

  const regexMap: Record<string, RegExp> = {
    know: /<a\s+[^>]*href=(?:"|')\/knowview\/([a-f0-9\-]+)(?:"|')[^>]*>([^<]+)<\/a>/gi,
    fqa: /<a\s+[^>]*href=(?:"|')\/fqa\/view\/([a-f0-9\-]+)(?:"|')[^>]*>([^<]+)<\/a>/gi,
  };
  const linkRegex = regexMap[model] || regexMap.know;

  let matches: RegExpExecArray | null;
  while ((matches = linkRegex.exec(text)) !== null) {
    const id = matches[1];
    const title = matches[2].trim();
    links.push({ title, id });
  }
  return links;
}
