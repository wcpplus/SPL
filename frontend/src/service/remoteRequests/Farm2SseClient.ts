/**
 * SSE-over-fetch 客户端：替代原生 EventSource。
 *
 * 为什么不用 EventSource：项目采用 JWT（local 模式）认证，token 通过请求头 "token" 传递，
 * 而原生 EventSource 不支持自定义请求头，导致 SSE 请求只能匿名发出，
 * 后端被迫对相关接口 permitAll（无法做会话属主校验）。改用 fetch + ReadableStream 后：
 *   1. 可以携带 token 请求头，后端属主校验生效；
 *   2. 可通过 AbortController 主动中断（组件卸载时停止接收）；
 *   3. 服务端正常结束（流完成）与异常断开可区分，不会像 EventSource 那样混为 onerror。
 *
 * 协议与后端 SseEmitter 输出一致：事件帧以空行分隔，支持 event:/data: 行与多行 data。
 */
import { useUserInfoStore } from '@/store/useUserInfoStore';
import farmHtmlConfig from '@/hook/farmHtmlConfig';
import { refreshJwt } from '@/service/remoteRequests/axiosClient';

export interface SseHandlers {
  /** 收到一帧事件；eventName 缺省为 'message'（与 EventSource 行为一致） */
  onMessage: (data: string, eventName: string) => void;
  /** 服务端正常结束流（HTTP 200 且 body 读完）。调用后不再触发 onError */
  onEnded?: () => void;
  /** 连接建立失败 / 网络中断 / 非 2xx 响应。message 为人类可读原因 */
  onError?: (err: Error) => void;
}

export class Farm2SseClient {
  private controller: AbortController | null = null;
  /** 主动 close 后置 true，后续回调一律忽略（防止中断后仍写入 UI） */
  private closed = false;

  private constructor() { }

  /**
   * 建立 SSE 连接（自动携带 JWT token 头）。返回客户端实例，用 close() 中断。
   */
  static connect(url: string, handlers: SseHandlers): Farm2SseClient {
    const client = new Farm2SseClient();
    client.controller = new AbortController();

    void client.open(url, handlers);
    return client;
  }

  /** 异步建连：先按认证模式准备好凭证（local 模式按需刷新 JWT），再发起 fetch */
  private async open(url: string, handlers: SseHandlers): Promise<void> {
    const headers: Record<string, string> = { Accept: 'text/event-stream' };
    // local（JWT 存储）模式：与 axios 拦截器对齐，建连前按需刷新 JWT（30 分钟 TTL），
    // 避免携带过期 token 被后端判为匿名；cookie 模式下后端从 Cookie 取 JWT，无需此步骤
    if (farmHtmlConfig.isJwtModel('local')) {
      try {
        const userInfo = useUserInfoStore();
        const jwt = await refreshJwt();
        if (jwt) {
          userInfo.refreshJwt(jwt);
        }
      } catch {
        // 刷新失败不阻断建连：按当前 token（或匿名）发出，由后端决定应答
      }
    }
    const token = useUserInfoStore().getJwt;
    if (token) {
      headers['token'] = token;
    }
    const client = this;
    // 凭证准备期间（refreshJwt 为异步）组件可能已卸载并调用了 close：此时直接放弃建连
    if (client.closed || !client.controller) {
      return;
    }

    // credentials:'include'：与 axios 的 withCredentials:true 对齐。
    // 项目 JWT 为 cookie 模式（farm2.conf.auth.jwt.model=cookie）时，会话凭证在 Cookie 里，
    // fetch 默认 'same-origin' 在跨域部署（页面与 API 不同源）时不带 Cookie，
    // 后端会把请求识别为匿名 → 属主校验拒绝（"无权访问该会话"）。
    fetch(url, { headers, signal: client.controller.signal, credentials: 'include' })
      .then((response) => {
        if (!response.ok) {
          throw new Error(`SSE 请求失败：HTTP ${response.status}`);
        }
        if (!response.body) {
          throw new Error('SSE 响应无数据流');
        }
        return client.pump(response.body.getReader(), handlers);
      })
      .then(() => {
        if (!client.closed) {
          client.closed = true;
          handlers.onEnded?.();
        }
      })
      .catch((err: Error) => {
        if (client.closed) {
          return; // 主动 close 引发的 AbortError 不上报
        }
        client.closed = true;
        if (err?.name === 'AbortError') {
          handlers.onEnded?.();
        } else {
          handlers.onError?.(err);
        }
      });
  }

  /** 主动中断连接（组件卸载/用户点停止时调用）。幂等 */
  close(): void {
    if (this.closed) {
      return;
    }
    this.closed = true;
    this.controller?.abort();
    this.controller = null;
  }

  isActive(): boolean {
    return !this.closed;
  }

  /** 循环读取流并按 SSE 帧切分、解析、分发 */
  private async pump(reader: ReadableStreamDefaultReader<Uint8Array>, handlers: SseHandlers): Promise<void> {
    const decoder = new TextDecoder();
    let buffer = '';
    for (; ;) {
      const { done, value } = await reader.read();
      if (done) {
        break;
      }
      buffer += decoder.decode(value, { stream: true });
      // 帧边界：空行（兼容 \n\n 与 \r\n\r\n）
      let sepIndex: number;
       
      while ((sepIndex = buffer.search(/\r?\n\r?\n/)) >= 0) {
        const rawFrame = buffer.slice(0, sepIndex);
        buffer = buffer.slice(sepIndex).replace(/^\r?\n\r?\n/, '');
        this.dispatchFrame(rawFrame, handlers);
      }
    }
    // 流末尾残留的不足一帧的数据：按一帧处理（容忍服务端未以空行收尾）
    if (buffer.trim().length > 0) {
      this.dispatchFrame(buffer, handlers);
    }
  }

  /** 解析单帧：event 名 + 多行 data 合并，按 SSE 规范去掉 data: 后的一个前导空格 */
  private dispatchFrame(rawFrame: string, handlers: SseHandlers): void {
    let eventName = 'message';
    const dataLines: string[] = [];
    for (const line of rawFrame.split(/\r?\n/)) {
      if (line.startsWith(':')) {
        continue; // 注释/心跳行
      }
      if (line.startsWith('event:')) {
        eventName = line.slice(6).replace(/^ /, '');
      } else if (line.startsWith('data:')) {
        dataLines.push(line.slice(5).replace(/^ /, ''));
      }
    }
    if (dataLines.length > 0) {
      handlers.onMessage(dataLines.join('\n'), eventName);
    }
  }
}

export default Farm2SseClient;
