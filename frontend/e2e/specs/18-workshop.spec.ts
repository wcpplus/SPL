import { test, expect } from '@playwright/test';
import { uiLogin } from '../helpers/auth';
import { seedIndicator, teardownE2E } from '../helpers/api';
import {
  createProject, addEvalGroup, selectTreeNode, setPanelWeight,
  addUnit, attachIndicator, setGitemWeight, setGitemVeto, setItemAggr,
  runValidation, validationSummary,
} from '../helpers/ui';
import { PREFIX } from '../helpers/env';

/**
 * L3-⑱ 车间计件与扣分卡（17 号套，加减分高频+不对称斜率）。
 * 月度 NOGRADE；直接计件组（工时销售额×0.06 公式）+杂项奖惩组（PDI 漏检 −20/救援值班 +15
 * 两条 option 触发 VETO add）+综合达成组（case_range 不对称斜率：超 1 每点奖 10%、
 * 低于 1 每点罚 5%，基准 100 分折算）；单元=自评+部门主管；校验零错误。
 */
test.describe('L3 车间计件扣分卡真实录入', () => {
  const name = '车间计件_L3';
  const prokey = 'l3_ws';

  test.beforeEach(async ({ page }) => {
    await uiLogin(page);
    await teardownE2E(page);
  });

  test.afterEach(async ({ page }) => {
    await teardownE2E(page);
  });

  test('计件公式+双加减分+不对称斜率，校验零错误', async ({ page }) => {
    const P = PREFIX + 'l3_ws_';
    await seedIndicator(page, {
      indkey: 'l3_ws_output', name: '工时销售额_L3',
      values: [{ valuekey: 'vn', name: '产值额', valuetype: '3', scale: 2 }],
      scoreformula: `{grp.unit.item.${P}output.vn}*0.06`,
    });
    await seedIndicator(page, {
      indkey: 'l3_ws_pdi', name: 'PDI 漏检_L3',
      values: [{
        valuekey: 'vc', name: '漏检情况', valuetype: '11', scale: 2,
        options: [
          { label: '发生', value: 'opt_aaaaaaaa', score: 0 },
          { label: '无', value: 'opt_bbbbbbbb', score: 0 },
        ],
      }],
    });
    await seedIndicator(page, {
      indkey: 'l3_ws_rescue', name: '救援值班_L3',
      values: [{
        valuekey: 'vc', name: '值班情况', valuetype: '11', scale: 2,
        options: [
          { label: '参与', value: 'opt_aaaaaaaa', score: 0 },
          { label: '未参与', value: 'opt_bbbbbbbb', score: 0 },
        ],
      }],
    });
    await seedIndicator(page, {
      indkey: 'l3_ws_rate', name: '综合达成率_L3',
      values: [{ valuekey: 'vn', name: '达成率', valuetype: '3', scale: 4 }],
      //不对称斜率：≥1 每超 0.01 加 1 分（100 封顶），<1 每低 0.01 扣 0.5 分
      scoreformula: `case_range({grp.unit.item.${P}rate.vn},60,0.8,80,0.9,100,1.0,110,1.1,110)`,
    });

    //建项目（月度不定档——创建默认即不定档）并进设计页
    await createProject(page, { name, prokey, cycleLabel: '月度' });

    //直接计件组：产值公式
    await addEvalGroup(page, '直接计件', 'g_piece');
    await selectTreeNode(page, '直接计件');
    await setPanelWeight(page, 50);
    await addUnit(page, { name: '班组长评', key: 'u_p', weight: 100, typeLabel: '直属上级' });
    await attachIndicator(page, PREFIX + '工时销售额_L3');
    await setGitemWeight(page, PREFIX + '工时销售额_L3', 100);

    //杂项奖惩组：PDI 漏检 −20 / 救援值班 +15（option 触发 add，作用域=总分）
    await selectTreeNode(page, '总分');
    await addEvalGroup(page, '杂项奖惩', 'g_misc');
    await selectTreeNode(page, '杂项奖惩');
    await setPanelWeight(page, 30);
    await addUnit(page, { name: '主管评', key: 'u_m', weight: 100, typeLabel: '直属上级' });
    await attachIndicator(page, PREFIX + 'PDI 漏检_L3');
    await setGitemWeight(page, PREFIX + 'PDI 漏检_L3', 0);
    await setGitemVeto(page, PREFIX + 'PDI 漏检_L3', {
      valueName: '漏检情况', optLabel: '发生', action: 'add', scopeText: '总分（总分）', value: -20,
    });
    await attachIndicator(page, PREFIX + '救援值班_L3');
    await setGitemWeight(page, PREFIX + '救援值班_L3', 0);
    await setGitemVeto(page, PREFIX + '救援值班_L3', {
      valueName: '值班情况', optLabel: '参与', action: 'add', scopeText: '总分（总分）', value: 15,
    });
    //纯加减分规则组不参与权重（weighted_sum 权重合计须 100，E4）：切"取平均分"
    await setItemAggr(page, '取平均分（指标权重不参与）');

    //综合达成组：不对称斜率
    await selectTreeNode(page, '总分');
    await addEvalGroup(page, '综合达成', 'g_rate');
    await selectTreeNode(page, '综合达成');
    await setPanelWeight(page, 20);
    await addUnit(page, { name: '自评', key: 'u_r', weight: 100, typeLabel: '本人' });
    await attachIndicator(page, PREFIX + '综合达成率_L3');
    await setGitemWeight(page, PREFIX + '综合达成率_L3', 100);

    await runValidation(page);
    expect(await validationSummary(page)).toContain('未发现错误');
  });
});
