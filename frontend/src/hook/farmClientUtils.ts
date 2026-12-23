import farm2Request from "@/service/remoteRequests/Farm2Request";
import type { DataResponse } from "@/types/commons/DataResponse";
import { RequestTypeEnum } from "@/types/commons/RequestTypeEnum";
import notice from "@/components/msg/FarmNotice";
import { shouldIgnoreRequestError } from "@/service/remoteRequests/authError";
import type { Ref } from "vue";

/**
 * 统一处理数据请求失败：
 *  - 正在跳转登录页 / 请求被中止（页面卸载）时静默，不弹通知，消除未登录访问首页时一闪而过的报错；
 *  - 其它真实错误才弹错误提示。
 */
const handleRequestError = (msg: unknown): void => {
  if (shouldIgnoreRequestError(msg)) return;
  notice.byError((msg as Error)?.message ?? (msg as string));
};
/**
 * 获得一个远程数字
 * @param url 资源地址
 * @param handle  处理获取的数字
 */
function getNum(url: string, handle: (num: number) => void, data?: object) {
  farm2Request
    .submit(url, RequestTypeEnum.post, null, data)
    .then((response: DataResponse) => {
      handle(response.data as number);
    })
    .catch((msg: unknown) => {
      handleRequestError(msg); // 报错（跳转登录/中止等静默忽略）
    });
}
/**
 * 获得一个远程对象数组
 * @param url
 * @param data
 * @param handle
 */
function postList(
  url: string,
  data: object,
  handle: (list: []) => void,
  isLoading?: Ref<boolean, boolean> | null
) {
  if (isLoading) {
    isLoading.value = true;
  }
  setTimeout(() => {
    farm2Request
      .submit(url, RequestTypeEnum.post, null, data)
      .then((response: DataResponse) => {
        if (isLoading) {
          isLoading.value = false;
        }
        handle(response.data as []);
      })
      .catch((msg: unknown) => {
        if (isLoading) {
          isLoading.value = false;
        }
        handleRequestError(msg); // 报错（跳转登录/中止等静默忽略）
      });
  }, 100);
}
function postObject(
  url: string,
  data: object,
  handle: (obj: object) => void,
  isLoading?: Ref<boolean, boolean> | null
) {
  if (isLoading) {
    isLoading.value = true;
  }
  setTimeout(() => {
    farm2Request
      .submit(url, RequestTypeEnum.post, null, data)
      .then((response: DataResponse) => {
        if (isLoading) {
          isLoading.value = false;
        }
        handle(response.data as object);
      })
      .catch((msg: unknown) => {
        if (isLoading) {
          isLoading.value = false;
        }
        handleRequestError(msg); // 报错（跳转登录/中止等静默忽略）
      });
  }, 100);
}

export default {
  getNum,
  postList,
  postObject,
};
