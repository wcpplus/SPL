import { test, expect } from '@playwright/test';
import { uiLogin } from '../helpers/auth';
import { seedIndicator, teardownE2E } from '../helpers/api';
import {
  createProject, addEvalGroup, selectTreeNode, setPanelWeight,
  addUnit, attachIndicator, setGitemWeight, setGitemTarget, setGitemVeto,
  runValidation, validationSummary,
} from '../helpers/ui';
import { PREFIX } from '../helpers/env';

/**
 * L3-⑮ 央企负责人（06 号套，双周期）：任期=不定期项目+三档目标+数值触发加减分。
 * 项目 A 年度经营业绩（四档 A/B/C/D）：经济效益指标配三档目标+安全事件扣分（number 触发 add 负值）；
 * 项目 B 任期经营业绩（**周期=不定期**，NOGRADE，三年一届实例手工建档）；校验零错误。
 */
test.describe('L3 央企负责人双周期真实录入', () => {
  const yearName = '央企年度_L3';
  const yearKey = 'l3_soe';
  const termName = '央企任期_L3';
  const termKey = 'l3_soe_term';

  test.beforeEach(async ({ page }) => {
    await uiLogin(page);
    await teardownE2E(page);
  });

  test.afterEach(async ({ page }) => {
    await teardownE2E(page);
  });

  test('年度四档+不定期任期项目，校验零错误', async ({ page }) => {
    await seedIndicator(page, {
      indkey: 'l3_soe_profit', name: '利润总额_L3',
      values: [{ valuekey: 'vn', name: '利润额', valuetype: '3', scale: 2 }],
    });
    await seedIndicator(page, {
      indkey: 'l3_soe_accident', name: '安全环保事件_L3',
      values: [{ valuekey: 'vn', name: '事件数', valuetype: '3', scale: 0 }],
    });

    //项目 A：年度经营业绩（四档+三档目标+事件扣分）
    await createProject(page, {
      name: yearName, prokey: yearKey, cycleLabel: '年度',
      grades: [{ min: 90 }, { min: 80, max: 90 }, { min: 70, max: 80 }, { max: 70 }],
    });
    await addEvalGroup(page, '经济效益', 'g_profit');
    await selectTreeNode(page, '经济效益');
    await setPanelWeight(page, 100);
    await addUnit(page, { name: '国资委评', key: 'u_sasac', weight: 100, typeLabel: '直属上级' });
    await attachIndicator(page, PREFIX + '利润总额_L3');
    await setGitemWeight(page, PREFIX + '利润总额_L3', 100);
    await setGitemTarget(page, PREFIX + '利润总额_L3', '利润额',
      { base: 8000, target: 10000, stretch: 12000 });
    await attachIndicator(page, PREFIX + '安全环保事件_L3');
    await setGitemWeight(page, PREFIX + '安全环保事件_L3', 0);
    await setGitemVeto(page, PREFIX + '安全环保事件_L3', {
      valueName: '事件数', rangeMin: 1, action: 'add', scopeText: '总分（总分）', value: -10,
    });
    await runValidation(page);
    expect(await validationSummary(page)).toContain('未发现错误');
    await page.goto('/system/perfproject');

    //项目 B：任期经营业绩（周期=不定期 5；一/二/三档目标同构；不定档=创建默认）
    await createProject(page, { name: termName, prokey: termKey, cycleLabel: '不定期' });
    await addEvalGroup(page, '任期效益', 'g_term');
    await selectTreeNode(page, '任期效益');
    await setPanelWeight(page, 100);
    await addUnit(page, { name: '国资委评', key: 'u_t', weight: 100, typeLabel: '直属上级' });
    await attachIndicator(page, PREFIX + '利润总额_L3');
    await setGitemWeight(page, PREFIX + '利润总额_L3', 100);
    await setGitemTarget(page, PREFIX + '利润总额_L3', '利润额',
      { base: 24000, target: 30000, stretch: 36000 });

    await runValidation(page);
    expect(await validationSummary(page)).toContain('未发现错误');
  });
});
