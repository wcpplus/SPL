import farmConfig from "@/hook/farmConfig";
import type { DataQuery } from "@/types/commons/DataQuery";
import type { DataResult } from "@/types/commons/DataResult";
import type { DataResponse } from "@/types/commons/DataResponse";
import { RequestTypeEnum } from "@/types/commons/RequestTypeEnum";
import type { Ref } from "vue";
import apiClient from "./axiosClient"; // 引入你创建的Axios实例
import type { AxiosProgressEvent, AxiosRequestConfig } from "axios";

//执行条件查询
const search = async (
  url_query: string,
  query: DataQuery,
  isLoading?: Ref<boolean, boolean>
): Promise<DataResult> => {
  try {
    // 发送 POST 请求到 Spring Boot 服务器
    if (isLoading) {
      isLoading.value = true;
    }
    // 未显式指定每页条数时补系统默认值（翻页/切档/弹窗取足量等显式值一律透传）；
    // 浅拷贝发请求，不污染调用方的 reactive query 对象
    const queryPayload: DataQuery = { ...query };
    if (queryPayload.pageSize === null || queryPayload.pageSize === undefined) {
      queryPayload.pageSize = farmConfig.getDefaultPageSize();
    }
    const response = await apiClient.post(url_query, queryPayload);
    if (isLoading) {
      setTimeout(function () {
        isLoading.value = false;
      }, 300);
    }
    const farmResponse = response.data as DataResponse;

    // 检查响应状态码是否为 200-299 之外的状态
    if (!response || !response.data) {
      throw new Error("Invalid response from server");
    }
    if (farmResponse.code === 1) {
      return farmResponse.data as DataResult;
    } else {
      throw new Error(farmResponse.msg);
    }
  } catch (error) {
    if (isLoading) {
      isLoading.value = false;
    }
    // 处理 Axios 错误
    throw error;
  }
};

//执行数据新增，修改等
const submit = async (
  requestUrl: string,
  type: RequestTypeEnum,
  isLoading?: Ref<boolean, boolean> | null,
  requestData?: unknown,
  timeout?: number
): Promise<DataResponse> => {
  try {
    if (isLoading) {
      isLoading.value = true;
    }
    const config: AxiosRequestConfig = {
      method: type,
      url: "/" + requestUrl,
      data: requestData,
    };
    if (timeout !== undefined) {
      config.timeout = timeout;
    }
    // 发送 POST 请求到 Spring Boot 服务器
    const response = await apiClient.request(config);

    if (isLoading) {
      isLoading.value = false;
    }
    const farmResponse = response.data as DataResponse;
    // 检查响应状态码是否为 200-299 之外的状态
    if (!response || !response.data) {
      throw new Error("Invalid response from server");
    }
    if (farmResponse.code === 1) {
      return farmResponse;
    } else {
      throw new Error(farmResponse.msg);
    }
  } catch (error) {
    // 处理 Axios 错误
    if (isLoading) {
      isLoading.value = false;
    }
    throw error;
  }
};

// 封装文件上传方法
const uploadFile = async (
  requestUrl: string,
  isLoading: Ref<boolean>,
  file: File,
  onUploadProgress?: (progressPercentage: number) => void
): Promise<DataResponse> => {
  // 设置加载状态为true
  isLoading.value = true;
  try {
    const formData = new FormData();
    formData.append("file", file);
    const response = await apiClient.post(requestUrl, formData, {
      headers: {
        "Content-Type": "multipart/form-data",
      },
      onUploadProgress: (progressEvent: AxiosProgressEvent) => {
        if (progressEvent.total && progressEvent.loaded) {
          const progressPercentage = Math.round(
            (progressEvent.loaded * 100) / progressEvent.total
          );
          // 如果提供了进度回调函数，则调用它
          if (onUploadProgress) {
            onUploadProgress(progressPercentage);
          }
        }
      },
      timeout: 0, //不限制超时时间
    });
    const farmResponse = response.data as DataResponse;
    // 检查响应状态码是否为 200-299 之外的状态
    if (!response || !response.data) {
      throw new Error("Invalid response from server");
    }
    if (farmResponse.code === 1) {
      return farmResponse;
    } else {
      throw new Error(farmResponse.msg);
    }
  } catch (error) {
    // 处理 Axios 错误
    isLoading.value = false;
    throw error;
  } finally {
    // 设置加载状态为false
    isLoading.value = false;
  }
};

const getFullPath = (path: string) => {
  return (apiClient.defaults.baseURL ? apiClient.defaults.baseURL : "/") + path;
};

const getBaseUrl = () => {
  return apiClient.defaults.baseURL;
};

const downloadFile = async (
  id: string,
  filename: string,
  startFunc?: () => void,
  completeFunc?: () => void
) => {
  try {
    if (startFunc) {
      startFunc();
    }
    // 发送GET请求以获取文件
    const response = await apiClient.request({
      method: "get",
      url: "api/files/download/" + id, // 替换为你的实际API路径
      responseType: "blob", // 确保接收的是二进制流
      onDownloadProgress: (progressEvent) => {
        const totalLength = progressEvent.total as number;
        if (totalLength !== null) {
          // 可以在这里更新UI，显示下载进度
        }
      },
      timeout: 0, //不限制超时时间
    });
    if (completeFunc) {
      completeFunc();
    }
    // 创建Blob对象
    const blob = new Blob([response.data], {
      type: response.headers["content-type"],
    });

    // 创建一个URL指向Blob对象
    const link = document.createElement("a");
    const href = window.URL.createObjectURL(blob);
    link.href = href;
    link.setAttribute("download", filename); // 使用从响应头中提取的文件名
    document.body.appendChild(link);

    // 触发点击事件开始下载
    link.click();

    // 下载完成后移除link元素并释放对象URL
    document.body.removeChild(link);
    window.URL.revokeObjectURL(href); // 释放通过URL.createObjectURL()创建的对象URL
  } catch (error) {
    console.error("下载过程中出现错误:", error);
    throw error; // 重新抛出错误以便调用者处理
  }
};

const downloadReport = async (
  apiUrl: string,
  query: object,
  filename: string,
  startFunc?: () => void,
  completeFunc?: () => void
) => {
  try {
    if (startFunc) {
      startFunc();
    }
    // 发送GET请求以获取文件
    const response = await apiClient.request({
      method: "post",
      url: apiUrl, // 替换为你的实际API路径
      data: query,
      responseType: "blob", // 确保接收的是二进制流
      onDownloadProgress: () => {
        // 如需展示下载进度，可在此通过回调上报（调试期 console.log 已移除）
      },
      timeout: 0, //不限制超时时间
    });
    // 业务失败时全局异常处理仍返回 200 + JSON（FarmResponseResult code=0），
    // responseType=blob 下错误体也是 Blob：识别 JSON 响应并解析 msg 抛出，
    // 避免把错误 JSON 当成 Excel 文件下载（超上限/无权限等场景）
    const contentType: string = response.headers["content-type"] ?? "";
    if (contentType.includes("application/json")) {
      const text = await (response.data as Blob).text();
      let msg = "导出失败";
      try {
        const result = JSON.parse(text) as DataResponse;
        if (result?.msg) msg = result.msg;
      } catch {
        // 非 JSON 文本时保留默认提示
      }
      throw new Error(msg);
    }

    if (completeFunc) {
      completeFunc();
    }

    // 创建Blob对象
    const blob = new Blob([response.data], {
      type: contentType,
    });

    // 创建一个URL指向Blob对象
    const link = document.createElement("a");
    const href = window.URL.createObjectURL(blob);
    link.href = href;
    link.setAttribute("download", filename); // 使用从响应头中提取的文件名
    document.body.appendChild(link);

    // 触发点击事件开始下载
    link.click();

    // 下载完成后移除link元素并释放对象URL
    document.body.removeChild(link);
    window.URL.revokeObjectURL(href); // 释放通过URL.createObjectURL()创建的对象URL
  } catch (error) {
    console.error("下载过程中出现错误:", error);
    throw error; // 重新抛出错误以便调用者处理
  }
};
const initBasePathToHtml = (html: string) => {
  const fullPath = getFullPath("");
  html = html.replaceAll("[FARM2_BASEPATH_FLAG]", fullPath);
  return html;
};
export default {
  search,
  initBasePathToHtml,
  submit,
  getFullPath,
  uploadFile,
  downloadFile,
  downloadReport,
  getBaseUrl,
};
