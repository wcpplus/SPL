import { test, expect } from '@playwright/test';
import { uiLogin } from '../helpers/auth';
import { seedIndicator, teardownE2E } from '../helpers/api';
import {
  createProject, addEvalGroup, selectTreeNode, setPanelWeight, addUnit,
  attachIndicator, setGitemWeight, runValidation, validationSummary,
  openRaterGroups, createRaterGroup, closeRaterGroups,
} from '../helpers/ui';
import { PREFIX } from '../helpers/env';

/**
 * L3-① 360 度素质评价（14 号基准套，旗舰全表达）：
 * 真实界面录入——不定档项目、单评价组、3 个 BARS 五档选项指标、
 * 上/平/下/自四评价人单元（360组匿名+人数上下限+去极值平均），
 * 最后点「校验方案」断言零错误。
 */
test.describe('L3 360 度方案真实录入', () => {
  const name = '360素质_L3';
  const prokey = 'l3_360';

  test.beforeEach(async ({ page }) => {
    await uiLogin(page);
    await teardownE2E(page);
  });

  test.afterEach(async ({ page }) => {
    await teardownE2E(page);
  });

  test('四角色单元+BARS 指标完整录入，校验零错误', async ({ page }) => {
    //指标库预置（API）：3 个 BARS 五档选项指标
    const bars = [
      { label: '显著不足', value: 'opt_aaaaaaaa', score: 1 },
      { label: '待提升', value: 'opt_bbbbbbbb', score: 2 },
      { label: '基本符合', value: 'opt_cccccccc', score: 3 },
      { label: '良好示范', value: 'opt_dddddddd', score: 4 },
      { label: '行为标杆', value: 'opt_eeeeeeee', score: 5 },
    ];
    await seedIndicator(page, {
      indkey: 'l3_strategy', name: '战略思维_L3',
      values: [{ valuekey: 'vc', name: '评级', valuetype: '11', scale: 2, options: bars }],
    });
    await seedIndicator(page, {
      indkey: 'l3_coach', name: '辅导下属_L3',
      values: [{ valuekey: 'vc', name: '评级', valuetype: '11', scale: 2, options: bars }],
    });
    await seedIndicator(page, {
      indkey: 'l3_team', name: '团队建设_L3',
      values: [{ valuekey: 'vc', name: '评级', valuetype: '11', scale: 2, options: bars }],
    });

    //建项目（半年·不定档——创建默认即不定档）并进设计页
    await createProject(page, { name, prokey, cycleLabel: '半年' });

    //根组下建评价组
    await addEvalGroup(page, '管理素质360', 'g360');
    await selectTreeNode(page, '管理素质360');
    await setPanelWeight(page, 100);

    //360评价人组（项目级；6型单元引用；每组抽 5 人评价，最少 3 张有效票才出分）
    await openRaterGroups(page);
    await createRaterGroup(page, { name: '平级互评组_L3', raterCount: 5, minVotes: 3 });
    await createRaterGroup(page, { name: '下级评价组_L3', raterCount: 5, minVotes: 3 });
    await closeRaterGroups(page);

    //四评价人单元：上级40（直属上级，单票无聚合卡）/平级30（360组匿名3~8）/下级20/自评10（本人单票）
    await addUnit(page, {
      name: '上级评', key: 'u_boss', weight: 40, typeLabel: '直属上级',
    });
    await addUnit(page, {
      name: '平级评', key: 'u_peer', weight: 30, typeLabel: '360评价组',
      raterGroupName: '平级互评组_L3', aggrLabel: '去极值平均', trimN: 1,
      failsafeLabel: '跳过该单元', anonymous: true,
    });
    await addUnit(page, {
      name: '下级评', key: 'u_sub', weight: 20, typeLabel: '360评价组',
      raterGroupName: '下级评价组_L3', aggrLabel: '去极值平均', trimN: 1,
      failsafeLabel: '跳过该单元', anonymous: true,
    });
    await addUnit(page, {
      name: '自评', key: 'u_self', weight: 10, typeLabel: '本人',
    });

    //挂接 3 个 BARS 指标并配权重 40/30/30
    await attachIndicator(page, PREFIX + '战略思维_L3');
    await setGitemWeight(page, PREFIX + '战略思维_L3', 40);
    await attachIndicator(page, PREFIX + '辅导下属_L3');
    await setGitemWeight(page, PREFIX + '辅导下属_L3', 30);
    await attachIndicator(page, PREFIX + '团队建设_L3');
    await setGitemWeight(page, PREFIX + '团队建设_L3', 30);

    //发布前校验：零错误（允许有提醒）
    await runValidation(page);
    const summary = await validationSummary(page);
    expect(summary).toContain('未发现错误');
  });
});
