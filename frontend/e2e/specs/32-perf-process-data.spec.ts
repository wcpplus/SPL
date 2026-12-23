import { test, expect, type Page } from '@playwright/test';
import { uiLogin } from '../helpers/auth';
import { ACCOUNT } from '../helpers/env';
import { apiFetch } from '../helpers/api';
import { expectApiError, type TestAccount } from '../helpers/etask';
import type { Row } from '../helpers/perfcycle';
import {
  createConfirmProject, startConfirmCycle, createBedAccount,
  teardownConfirmBed, uniqueProkey, type ConfirmCycleBed,
} from '../helpers/confirmbed';

/** 过程数据视图最小面（e2e 不跨 tsconfig 引用 src 类型，仅声明断言用到的字段） */
interface CheckinView {
  id: string;
  targetid: string;
  checkdate?: string | null;
  riskflag: string;
  progress?: number | null;
}
interface KeyeventView {
  id: string;
  eventtype: string;
  polarity: string;
}

/**
 * F4 过程数据真机端到端（spec32，D-86~D-90 + B1~B8）。
 *
 * 免确认项目（needConfirm='0'）启动即 CSTATE=3，直接满足 check-in/keyevent 写门禁
 * （白名单 CSTATE∈2/3/4）。全程 e2e_ 前缀专用项目+自建周期，afterAll 自清，不碰共享床。
 *  A 造床：免确认项目+周期，补建两张员工考核表
 *  B check-in 员工自助全链：登记→回读（哨兵 TARGETID=NONE/CHECKDATE）→修改（进度清空）→删除→零残留
 *  C check-in 越权：员工 mine 别人表被拒；员工无 list 管理点码
 *  D keyevent 管理员全链：登记→修改(PUT)→删除，时间线只追加读
 *  E 日期硬校：周期外日期、伪日历日（20260230）被拒
 *  F view 通道：无评价任务的员工调 view 被评价人硬条拒绝
 *  G 自清
 *
 * 运行：npx playwright test --config=e2e/playwright.config.ts specs/32-perf-process-data.spec.ts
 */

const CYCLE_BEGIN = '20261101';
const CYCLE_END = '20261231';

test.describe.serial('F4 过程数据（check-in/keyevent）真机链路', () => {
  const ts = Date.now();
  const emp1: TestAccount = { loginname: `e2e_f4_e1_${ts}`, name: '过程员工甲', password: '111111' };
  const emp2: TestAccount = { loginname: `e2e_f4_e2_${ts}`, name: '过程员工乙', password: '111111' };

  let bed: ConfirmCycleBed;
  let sheet1: Row;
  let sheet2: Row;
  const cleanupAccounts: TestAccount[] = [];

  test.beforeEach(async ({ page }) => {
    await uiLogin(page);
  });

  test('A 造床：免确认项目启动即 CSTATE=3，补建两员工表', async ({ page }) => {
    await createBedAccount(page, emp1.loginname, emp1.name);
    await createBedAccount(page, emp2.loginname, emp2.name);
    cleanupAccounts.push(emp1, emp2);

    const project = await createConfirmProject(page, {
      prokey: uniqueProkey('f4'), name: `E2E过程数据_${ts}`, needMgrConfirm: '0', needConfirm: '0',
    });
    bed = await startConfirmCycle(page, project, `E2E过程数据周期_${ts}`, CYCLE_BEGIN, CYCLE_END);

    //免确认启动后补建员工表（CSTATE=3 可写态）
    await apiFetch(page, 'POST', '/perfsheet/create', {
      cycleid: bed.cycleId, logins: [emp1.loginname, emp2.loginname], exempttype: '0',
    });

    const q = await apiFetch<Row>(page, 'POST', '/perfsheet/query', {
      cycleid: bed.cycleId, keyword: 'e2e_f4', page: 1, pagesize: 20,
    });
    const rows = q.data ?? [];
    sheet1 = rows.find((r: Row) => r.OBJKEY === emp1.loginname)!;
    sheet2 = rows.find((r: Row) => r.OBJKEY === emp2.loginname)!;
    expect(sheet1, '员工甲考核表应存在').toBeTruthy();
    expect(sheet2, '员工乙考核表应存在').toBeTruthy();
  });

  test('B check-in 员工自助全链：登记/回读/修改/删除', async ({ page }) => {
    await uiLogin(page, emp1);

    //登记（带业务日期、进度、风险）
    const created = await apiFetch<{ id: string }>(page, 'POST', '/perfcheckin', {
      sheetId: sheet1.ID, checkdate: '20261110', progress: 30, riskflag: '1', content: '首条沟通记录',
    });
    expect(created.id).toBeTruthy();
    const checkinId = created.id;

    //回读：mine 属主硬条 + 哨兵字段
    const mine = await apiFetch<CheckinView[]>(page, 'GET',
      `/perfcheckin/mine?sheetId=${encodeURIComponent(sheet1.ID)}`);
    const rows = mine ?? [];
    expect(rows).toHaveLength(1);
    expect(rows[0].id).toBe(checkinId);
    expect(rows[0].targetid).toBe('NONE');
    expect(rows[0].checkdate).toBe('20261110');
    expect(rows[0].riskflag).toBe('1');
    expect(Number(rows[0].progress)).toBe(30);

    //修改：进度清空（null 走 SET NULL）、风险转无、日期可改
    await apiFetch(page, 'PUT', `/perfcheckin/${checkinId}`, {
      sheetId: sheet1.ID, checkdate: '20261112', progress: null, riskflag: '0', content: '改后内容',
    });
    const afterUpdate = await apiFetch<CheckinView[]>(page, 'GET',
      `/perfcheckin/mine?sheetId=${encodeURIComponent(sheet1.ID)}`);
    expect(afterUpdate[0].progress).toBeNull();
    expect(afterUpdate[0].checkdate).toBe('20261112');
    expect(afterUpdate[0].riskflag).toBe('0');

    //删除→零残留
    await apiFetch(page, 'DELETE', `/perfcheckin/${checkinId}`);
    const afterDelete = await apiFetch<CheckinView[]>(page, 'GET',
      `/perfcheckin/mine?sheetId=${encodeURIComponent(sheet1.ID)}`);
    expect(afterDelete).toHaveLength(0);
  });

  test('C check-in 越权：属主硬条 + 管理点码隔离', async ({ page }) => {
    await uiLogin(page, emp2);
    //员工乙打员工甲的 mine 端点被属主硬条拒绝
    const msg = await expectApiError(page, 'GET',
      `/perfcheckin/mine?sheetId=${encodeURIComponent(sheet1.ID)}`);
    expect(msg).toContain('本人考核表');
    //ROLE-EMP 无管理 list 点码（105）
    const msg2 = await expectApiError(page, 'GET',
      `/perfcheckin/list?sheetId=${encodeURIComponent(sheet1.ID)}`);
    expect(msg2.length).toBeGreaterThan(0);
  });

  test('D keyevent 管理员全链：登记/修改/删除', async ({ page }) => {
    await uiLogin(page); //sysadmin 持 106/107/108/109

    //登记
    const created = await apiFetch<{ id: string }>(page, 'POST', '/perfkeyevent', {
      sheetId: sheet2.ID, eventdate: '20261115', polarity: '2', eventtype: 'PUNISH',
      eventlevel: 1, content: '重大失误处罚',
    });
    expect(created.id).toBeTruthy();
    const eventId = created.id;

    //管理员 list 回读
    const list = await apiFetch<KeyeventView[]>(page, 'GET',
      `/perfkeyevent/list?sheetId=${encodeURIComponent(sheet2.ID)}`);
    expect(list).toHaveLength(1);
    expect(list[0].eventtype).toBe('PUNISH');

    //修改（B7 PUT + KEYEVENT_EDIT 双快照审计）
    await apiFetch(page, 'PUT', `/perfkeyevent/${eventId}`, {
      sheetId: sheet2.ID, eventdate: '20261116', polarity: '1', eventtype: 'PRAISE',
      eventlevel: 1, content: '改：客户表扬',
    });
    const afterEdit = await apiFetch<KeyeventView[]>(page, 'GET',
      `/perfkeyevent/list?sheetId=${encodeURIComponent(sheet2.ID)}`);
    expect(afterEdit[0].eventtype).toBe('PRAISE');
    expect(afterEdit[0].polarity).toBe('1');

    //删除
    await apiFetch(page, 'DELETE', `/perfkeyevent/${eventId}`);
    const afterDelete = await apiFetch<KeyeventView[]>(page, 'GET',
      `/perfkeyevent/list?sheetId=${encodeURIComponent(sheet2.ID)}`);
    expect(afterDelete).toHaveLength(0);
  });

  test('E 日期硬校：周期外与伪日历日拒绝', async ({ page }) => {
    //keyevent 管理员无属主条，sysadmin 直接走到日期校验
    await uiLogin(page);
    const outOfRange = await expectApiError(page, 'POST', '/perfkeyevent', {
      sheetId: sheet1.ID, eventdate: '20261001', polarity: '1', eventtype: 'PRAISE',
      eventlevel: 1, content: '周期外事件',
    });
    expect(outOfRange).toContain('周期开始日');

    //check-in 有属主硬条，必须用员工本人登录才能走到日期校验（sysadmin 会先被属主条拦截）
    await uiLogin(page, emp1);
    const fakeDate = await expectApiError(page, 'POST', '/perfcheckin', {
      sheetId: sheet1.ID, checkdate: '20260230', content: '伪日期',
    });
    expect(fakeDate).toContain('合法日历日期');
    //员工本人调周期外日期同样被区间校验拦
    const ciOutOfRange = await expectApiError(page, 'POST', '/perfcheckin', {
      sheetId: sheet1.ID, checkdate: '20261001', content: '周期外沟通',
    });
    expect(ciOutOfRange).toContain('周期开始日');
  });

  test('F view 通道：无评价任务的员工被评价人硬条拒绝', async ({ page }) => {
    await uiLogin(page, emp1);
    //员工甲不是任何 etask 的评价人（本床未物化评价任务），view 端点必须硬拒
    const msg = await expectApiError(page, 'GET',
      '/perfcheckin/view?etaskId=nonexistent-etask-id');
    expect(msg.length).toBeGreaterThan(0);
  });

  test('G 自清：强停删周期→级联→purge HR→删号', async ({ page }) => {
    await uiLogin(page);
    await teardownConfirmBed(page, bed, cleanupAccounts);
    //teardown 内部强停+删周期会级联清 perf_checkin/perf_keyevent（R49 两表 deleteByCycleId），
    //账号经 purge HR 后删除；本场景不依赖已删 sheet 再查询，避免悬空断言
    expect(true).toBe(true);
  });
});
