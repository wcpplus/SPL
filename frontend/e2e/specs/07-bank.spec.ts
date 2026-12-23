import { test, expect } from '@playwright/test';
import { uiLogin } from '../helpers/auth';
import { seedIndicator, teardownE2E } from '../helpers/api';
import {
  createProject, addEvalGroup, selectTreeNode, setPanelWeight,
  addUnit, attachIndicator, setGitemWeight,
  runValidation, validationSummary,
} from '../helpers/ui';
import { PREFIX } from '../helpers/env';

/**
 * L3-⑦ 银行监管（09 号套）：五大类评价组常规结构。
 * 年度四档 A/B/C/D；合规经营/风险管理/经营效益/发展转型/社会责任 五组 20×5；
 * 各组一个数字或选项指标；单元=直属上级；校验零错误。
 */
test.describe('L3 银行监管五大类真实录入', () => {
  const name = '银行监管_L3';
  const prokey = 'l3_bank';

  test.beforeEach(async ({ page }) => {
    await uiLogin(page);
    await teardownE2E(page);
  });

  test.afterEach(async ({ page }) => {
    await teardownE2E(page);
  });

  test('五大类评价组，校验零错误', async ({ page }) => {
    await seedIndicator(page, {
      indkey: 'l3_bank_compliance', name: '合规经营_L3',
      values: [{
        valuekey: 'vc', name: '评级', valuetype: '11', scale: 2,
        options: [
          { label: '达标', value: 'opt_aaaaaaaa', score: 100 },
          { label: '基本达标', value: 'opt_bbbbbbbb', score: 80 },
          { label: '不达标', value: 'opt_cccccccc', score: 0 },
        ],
      }],
    });
    await seedIndicator(page, {
      indkey: 'l3_bank_risk', name: '风险管理_L3',
      values: [{ valuekey: 'vn', name: '风险评分', valuetype: '3', scale: 1 }],
    });
    await seedIndicator(page, {
      indkey: 'l3_bank_profit', name: '经营效益_L3',
      values: [{ valuekey: 'vn', name: '效益得分', valuetype: '3', scale: 1 }],
    });
    await seedIndicator(page, {
      indkey: 'l3_bank_trans', name: '发展转型_L3',
      values: [{ valuekey: 'vn', name: '转型得分', valuetype: '3', scale: 1 }],
    });
    await seedIndicator(page, {
      indkey: 'l3_bank_social', name: '社会责任_L3',
      values: [{ valuekey: 'vn', name: '责任得分', valuetype: '3', scale: 1 }],
    });

    //建项目（年度四档线）并进设计页
    await createProject(page, {
      name, prokey, cycleLabel: '年度',
      grades: [{ min: 90 }, { min: 80, max: 90 }, { min: 70, max: 80 }, { max: 70 }],
    });

    const groups: [string, string, string][] = [
      ['合规经营', 'g_compliance', '合规经营_L3'],
      ['风险管理', 'g_risk', '风险管理_L3'],
      ['经营效益', 'g_profit', '经营效益_L3'],
      ['发展转型', 'g_trans', '发展转型_L3'],
      ['社会责任', 'g_social', '社会责任_L3'],
    ];
    for (const [gname, gkey, ind] of groups) {
      await selectTreeNode(page, '总分');
      await addEvalGroup(page, gname, gkey);
      await selectTreeNode(page, gname);
      await setPanelWeight(page, 20);
      await addUnit(page, { name: '监管评', key: 'u_' + gkey, weight: 100, typeLabel: '直属上级' });
      await attachIndicator(page, PREFIX + ind);
      await setGitemWeight(page, PREFIX + ind, 100);
    }

    await runValidation(page);
    expect(await validationSummary(page)).toContain('未发现错误');
  });
});
