import type { Page } from '@playwright/test';
import { apiFetch } from './api';
import { API_BASE, PREFIX } from './env';
import {
  createTestUser,
  deleteTestUser,
  clearUserMenuCache,
  type TestAccount,
} from './etask';

/**
 * 自带舞台型测试床公共设施（spec27/28/29/30/33/35/45 等复用）。
 *
 * 全程走 e2e_ 前缀的专用项目+自建周期，teardownConfirmBed 全量自清，不依赖任何手工共享数据。
 * 最小可启动方案形态照搬 perf100-bed.mjs 已验证序列：不定档项目→1 评价组→1 本人单元→
 * 1 指标→1 挂接（权重 100），过启动校验 E1；指标值定义可经 spec.values 自定义（如附件床）。
 *
 * 汇报关系走 HR 真实接口 /hrempmanager/change（只追加留痕）：
 *  - 上级账号必须先建（NONE 除外）；新生效日必须晚于旧记录生效日；
 *  - 拆链=换 NONE（旧记录填 ENDDATE+插 NONE 新记录），当前有效记录禁止物理删。
 */

export type Row = Record<string, any>;

/**
 * 建表类 POST 的 ID 提取（FarmResponseResult String 重载坑：POST /perfproject 等成功时
 * data=null、新 ID 在 msg）。三级回退同 perf100-bed.mjs 已验证口径：
 * data 本身是字符串→data.id 对象→msg。apiFetch 只返 data 盖不到 msg，故本 helper 独立取信封。
 */
async function apiId(page: Page, method: string, path: string, body?: unknown): Promise<string> {
  const result = await page.evaluate(
    async ({ base, method, path, body }) => {
      const token = sessionStorage.getItem('jwt') || '';
      const resp = await fetch(base + path, {
        method,
        headers: { 'Content-Type': 'application/json;charset=UTF-8', token },
        body: body === undefined ? undefined : JSON.stringify(body),
      });
      return resp.json().catch(() => ({}));
    },
    { base: API_BASE, method, path, body },
  );
  const wrapped = result as { code: number; msg?: string; data: unknown };
  if (wrapped.code !== 1) {
    throw new Error(`API ${method} ${path} 失败: ${wrapped.msg ?? ''}`);
  }
  if (typeof wrapped.data === 'string' && wrapped.data) {
    return wrapped.data;
  }
  const id = (wrapped.data as { id?: string } | null)?.id ?? wrapped.msg;
  if (!id) {
    throw new Error(`API ${method} ${path} 未返回新建 ID`);
  }
  return id;
}

export interface ConfirmProjectSpec {
  /** 项目 prokey，须 e2e_ 前缀且小写开头 */
  prokey: string;
  name: string;
  /** 双签 '1' / 仅本人 '0'（D-70） */
  needMgrConfirm: '0' | '1';
  /** 确认期限工作日，null=不限期 */
  confirmDays?: number | null;
  /**
   * 是否启用目标确认：'1' 确认态（启动 CSTATE=2，默认，spec30 用）；
   * '0' 免确认（启动即 CSTATE=3 评价阶段，F5 spec31 扫描器用）。
   */
  needConfirm?: '0' | '1';
  /**
   * 评价窗口偏移配置（{"start":"D-5","end":"D+10"}，以周期截止日为 D）。
   * 不传=单元无 WINDJSON，启动不建运行态窗口行；F5 spec31 须传，否则无窗口可扫描。
   */
  windjson?: string;
  /**
   * F7-S4：评价组类型，默认环评组 '2'；传 '4' 建共评组（全组共填一张 perf_shared_score）。
   */
  groupType?: '2' | '4';
  /**
   * 自定义指标值定义（默认=单个数字评分 score：整数 0~100、单位分、必填）。
   * spec28 附件床用它挂 7 型附件值（可与数字评分同指标共存）。
   */
  values?: BedIndicatorValue[];
}

/**自带床指标值规格（字段对齐 /perfindicator 入参，只列造床用到的最小面）*/
export interface BedIndicatorValue {
  valuekey: string;
  name: string;
  valuetype: string;
  isrequired?: string;
  scale?: number | null;
  minval?: number | null;
  maxval?: number | null;
  unit?: string | null;
  exnames?: string | null;
  options?: unknown[];
}

export interface ConfirmProjectBed {
  projectId: string;
  groupId: string;
  unitId: string;
  indicatorId: string;
}

export interface ConfirmCycleBed extends ConfirmProjectBed {
  cycleId: string;
  cycleName: string;
}

/** 建专用确认项目（needconfirm=1）+最小可启动方案，返回各结构 ID */
export async function createConfirmProject(
  page: Page,
  spec: ConfirmProjectSpec,
): Promise<ConfirmProjectBed> {
  const needConfirm = spec.needConfirm ?? '1';
  const projectId = await apiId(page, 'POST', '/perfproject', {
    name: spec.name,
    prokey: spec.prokey,
    cycletype: '2',
    nograde: '1',
    needconfirm: needConfirm,
    needmgrconfirm: spec.needMgrConfirm,
    confirmdays: spec.confirmDays ?? null,
  });

  const design = await apiFetch<{ groups: Row[] }>(
    page,
    'GET',
    `/perfproject/${projectId}/design`,
  );
  const root = design.groups.find((g) => g.parentid === 'NONE' || g.PARENTID === 'NONE');
  if (!root) {
    throw new Error('专用项目根组缺失：' + spec.prokey);
  }
  const groupType = spec.groupType ?? '2';
  const groupName = groupType === '4' ? '确认共评组' : '确认评价组';
  const groupId = await apiId(page, 'POST', '/perfgroup', {
    projectid: projectId,
    parentid: root.id,
    name: groupName,
    grpkey: spec.prokey + '_g',
    grouptype: groupType,
  });
  await apiFetch(page, 'PUT', '/perfgroup/' + groupId, {
    name: groupName,
    weight: 100,
    childaggr: 'weighted_sum',
  });

  const unitId = await apiId(page, 'POST', '/perfeunit', {
    groupid: groupId,
    name: '本人',
    unitkey: spec.prokey + '_s',
    evaltype: '1',
    evalref: 'NONE',
    failsafe: '1',
    unitaggr: 'avg',
    itemagg: 'weighted_sum',
    anonymous: '0',
    weight: 100,
    sortcode: 1,
    //F5 spec31：配窗后启动才物化 perf_cycle_window 运行态行；spec30 不传=undefined 序列化为缺省
    ...(spec.windjson ? { windjson: spec.windjson } : {}),
  });

  const indicatorId = await apiId(page, 'POST', '/perfindicator', {
    indkey: spec.prokey + '_i',
    name: spec.name + '-评分项',
    targetid: 'NONE',
    typeIds: [],
    //未传 values 回落历史默认：单个数字评分（0~100 必填整数）
    values: (spec.values ?? [{
      valuekey: 'score',
      name: '评分',
      valuetype: '3',
      scale: 0,
      minval: 0,
      maxval: 100,
      unit: '分',
      options: [],
      exnames: null,
      isrequired: '1',
      inputtip: null,
      validlen: null,
    }]).map((v) => ({
      scale: null, minval: null, maxval: null, unit: null,
      options: [], exnames: null, isrequired: '0', inputtip: null, validlen: null,
      ...v,
    })),
    scoreformula: null,
  });

  const gitemId = await apiId(page, 'POST', '/perfgitem', {
    groupid: groupId,
    indid: indicatorId,
    dynamicadd: '0',
    weight: 0,
  });
  await apiFetch(page, 'PUT', '/perfgitem/' + gitemId, { weight: 100, dynamicadd: '0' });

  return { projectId, groupId, unitId, indicatorId };
}

/** 启动专用确认周期（开始/结束日 yyyyMMdd），返回含 cycleId 的完整床描述 */
export async function startConfirmCycle(
  page: Page,
  bed: ConfirmProjectBed,
  cycleName: string,
  beginDate = '20261101',
  endDate = '20261231',
): Promise<ConfirmCycleBed> {
  //PUB-6：床项目方案配完先发布（夹具全程走定义层写口，落库是草稿，不发布会被启动硬闸拦住）
  await apiFetch(page, 'POST', '/perfproject/' + bed.projectId + '/publish', {});
  const started = await apiFetch<{ cycleId: string }>(page, 'POST', '/perfcycle/start', {
    projectid: bed.projectId,
    name: cycleName,
    begindate: beginDate,
    enddate: endDate,
  });
  return { ...bed, cycleId: started.cycleId, cycleName };
}

/** 建测试账号（幂等：同名残留先逻辑删）；ROLE-EMP 虚拟合并自动持 095~098 */
export async function createBedAccount(
  page: Page,
  loginname: string,
  name: string,
): Promise<TestAccount> {
  const account: TestAccount = { loginname, name, password: '111111' };
  await createTestUser(page, account);
  return account;
}

/**
 * 造汇报链：userkey 的直属上级=managerkey（手工线 RELTYPE=2）。
 * 同一员工重复造链必须传更晚的 startdate（HR 只追加规则），首链建议 '20260101'。
 */
export async function linkManager(
  page: Page,
  userkey: string,
  managerkey: string,
  startdate = '20260101',
): Promise<void> {
  await apiFetch(page, 'POST', '/hrempmanager/change', {
    userkey,
    managerkey,
    startdate,
    note: 'spec30 自动化造链',
  });
}

/** 拆链：直属上级置 NONE（startdate 须晚于造链日，默认 '20260201'） */
export async function unlinkManager(
  page: Page,
  userkey: string,
  startdate = '20260201',
): Promise<void> {
  await apiFetch(page, 'POST', '/hrempmanager/change', {
    userkey,
    managerkey: 'NONE',
    startdate,
    note: 'spec30 自动化拆链',
  });
}

/** 查员工当前有效汇报关系（STATE=1+ENDDATE=NONE），无有效记录返 undefined */
export async function currentManagerRecord(
  page: Page,
  userkey: string,
): Promise<Row | undefined> {
  //DataResult 信封（大写列行），与 etask.ts 查询同款：泛型给 Row 再取 data
  const r = await apiFetch<Row>(page, 'POST', '/hrempmanager/query', {
    page: 1,
    pageSize: 10,
    rules: [{ key: 'USERKEY', value: userkey, compara: '=' }],
  });
  const rows: Row[] = r.data ?? [];
  return rows.find((x: Row) => x.STATE === '1' && (x.ENDDATE === 'NONE' || x.ENDDATE == null));
}

/**
 * 全量自清（容错，任一步失败不阻断后续）：强停删周期→级联删项目→删指标→
 * purge HR 数据（任职/汇报/生命周期/角色绑定）→删账号→清菜单缓存。
 * 注意：造过汇报链的账号直接 DELETE /localuser 会被"存在 HR 业务数据"护栏拒绝
 * （错误在外层 catch 里被静默吞过，曾致 22 个活跃残留），必须先 purge 再删号。
 */
export async function teardownConfirmBed(
  page: Page,
  bed: ConfirmCycleBed,
  accounts: TestAccount[],
): Promise<void> {
  await apiFetch(page, 'POST', '/perfcycle/stop', {
    cycleid: bed.cycleId,
    reason: 'spec30 自清',
  }).catch(() => undefined);
  await apiFetch(page, 'DELETE', '/perfcycle/' + bed.cycleId).catch(() => undefined);
  await apiFetch(page, 'DELETE', '/perfproject/' + bed.projectId).catch(() => undefined);
  await apiFetch(page, 'DELETE', '/perfindicator/' + bed.indicatorId).catch(() => undefined);
  for (const account of accounts) {
    //purge 物理清 HR 业务数据（含汇报链，故无需再 unlink）；无 HR 数据时后端容错
    await apiFetch(page, 'POST', '/hremplifecycle/purge', { id: account.loginname })
      .catch((e) => console.log('purge HR 数据失败（可能本就无数据）：', (e as Error).message));
    await deleteTestUser(page, account.loginname).catch((e) =>
      console.log('删测试账号失败：', (e as Error).message));
  }
  await clearUserMenuCache(page).catch(() => undefined);
}

/**
 * 供 spec 生成唯一 prokey（PREFIX 统一前缀，teardown 按 e2e_ 识别）。
 * 紧凑形：e2e_ + tag 首字母 + 毫秒时间戳 base36（2026 年 8 位），全长 13；
 * 组/单元 key 上限 16，派生后缀只能再加 2 字符（_g/_s/_i），故不能用长拼接。
 */
export function uniqueProkey(tag: string): string {
  return PREFIX + tag.charAt(0) + Date.now().toString(36);
}
