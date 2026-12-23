/**
 * 员工管理档案动态字段元数据加载（v0.14.1）：
 * GET /api/hremproster/profilefields 返回当前发布档案模板可成列/可筛字段；
 * 模块级内存缓存按 version 失效（模板重新发布后下次进入页面自动刷新）。
 */
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { ProfileFieldsMeta } from './roster';

let cached: ProfileFieldsMeta | null = null;

/** 已缓存的元数据（未加载过为 null；同步读取用） */
export const cachedProfileFields = (): ProfileFieldsMeta | null => cached;

/**
 * 加载档案字段元数据（带缓存；force 强制刷新——模板刚发布/编辑后调用）
 */
export const loadProfileFields = (force = false): Promise<ProfileFieldsMeta> => {
  if (!force && cached) {
    return Promise.resolve(cached);
  }
  return farm2Request.submit('api/hremproster/profilefields', RequestTypeEnum.get, null)
    .then((response: DataResponse) => {
      cached = (response.data as ProfileFieldsMeta) || { version: '', fields: [] };
      return cached;
    });
};
