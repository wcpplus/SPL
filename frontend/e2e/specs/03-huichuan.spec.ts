import { test, expect } from '@playwright/test';
import { uiLogin } from '../helpers/auth';
import { seedIndicator, teardownE2E } from '../helpers/api';
import {
  createProject, addEvalGroup, selectTreeNode,
  setPanelWeight, addUnit, attachIndicator, setGitemWeight,
  setGroupFormula, setItemAggrFormula, addRefParam, overrideOptionScore,
  runValidation, validationSummary,
} from '../helpers/ui';
import { PREFIX } from '../helpers/env';

/**
 * L3-③ 汇川技术（11 号套，公式系统重点验证）：K1×K2×K3 三系数连乘。
 * 主项目年度·不定档；K1=聚合组公式 case_range({param.公司业绩})（跨项目引用参数+区间映射）；
 * K2=评分单元 itemagg 公式（P4-F0 已从组下沉）两系数相乘（组织绩效选项承载小数系数 1/0.95/0）；
 * K3=评价组挂绩效等级选项（档分锚点覆盖到小数 0.95）；根公式三组连乘；校验零错误。
 */
test.describe('L3 汇川三系数连乘真实录入', () => {
  const name = '汇川系数_L3';
  const prokey = 'l3_hc';
  const corpName = '公司业绩_L3';
  const corpKey = 'l3_hc_corp';

  test.beforeEach(async ({ page }) => {
    await uiLogin(page);
    await teardownE2E(page);
  });

  test.afterEach(async ({ page }) => {
    await teardownE2E(page);
  });

  test('引用参数+case_range+选项小数系数+根公式连乘，校验零错误', async ({ page }) => {
    //指标库预置（API）
    await seedIndicator(page, {
      indkey: 'l3_hc_profit', name: '净利润达成_L3',
      values: [{ valuekey: 'vn', name: '达成率', valuetype: '3', scale: 2 }],
    });
    await seedIndicator(page, {
      indkey: 'l3_hc_k2a', name: '经营业绩达成_L3',
      values: [{ valuekey: 'vn', name: '达成率', valuetype: '3', scale: 2 }],
    });
    await seedIndicator(page, {
      indkey: 'l3_hc_k2b', name: '组织绩效档位_L3',
      values: [{
        valuekey: 'vc', name: '档位', valuetype: '11', scale: 2,
        options: [
          { label: '达标', value: 'opt_aaaaaaaa', score: 1 },
          { label: '基本达标', value: 'opt_bbbbbbbb', score: 0.95 },
          { label: '未达标', value: 'opt_cccccccc', score: 0 },
        ],
      }],
    });
    await seedIndicator(page, {
      indkey: 'l3_hc_grade', name: '绩效等级_L3',
      values: [{
        valuekey: 'vc', name: '等级', valuetype: '11', scale: 2,
        options: [
          { label: 'A', value: 'opt_aaaaaaaa', score: 1 },
          { label: 'B', value: 'opt_bbbbbbbb', score: 1 },
          { label: 'C', value: 'opt_cccccccc', score: 1 },
          { label: 'D', value: 'opt_dddddddd', score: 0 },
        ],
      }],
    });

    //被引项目：公司业绩（年度不定档，根组挂净利润）
    await createProject(page, { name: corpName, prokey: corpKey, cycleLabel: '年度' });
    await addEvalGroup(page, '公司经营', 'g_corp');
    await selectTreeNode(page, '公司经营');
    await setPanelWeight(page, 100);
    await addUnit(page, { name: '财务评', key: 'u_fin', weight: 100, typeLabel: '直属上级' });
    await attachIndicator(page, PREFIX + '净利润达成_L3');
    await setGitemWeight(page, PREFIX + '净利润达成_L3', 100);
    //离开设计器（全屏抽屉），回项目列表建主项目
    await page.goto('/system/perfproject');

    //主项目：汇川系数（年度不定档）
    await createProject(page, { name, prokey, cycleLabel: '年度' });

    //组结构先行：K2/K3 两个评价组（K1 公司系数=引用参数内联根公式，不建组——走查原文形态）
    await addEvalGroup(page, 'K2板块层', 'k2');
    await selectTreeNode(page, '总分');
    await addEvalGroup(page, 'K3个人层', 'k3');

    //K3 个人层：绩效等级选项 + 档分锚点覆盖 B/C→0.95；引用参数在此声明（项目级命名空间）
    await selectTreeNode(page, 'K3个人层');
    await setPanelWeight(page, 0);
    await addUnit(page, { name: '自评', key: 'u_k3', weight: 100, typeLabel: '本人' });
    await attachIndicator(page, PREFIX + '绩效等级_L3');
    await setGitemWeight(page, PREFIX + '绩效等级_L3', 100);
    await overrideOptionScore(page, PREFIX + '绩效等级_L3', 'B', 0.95);
    await overrideOptionScore(page, PREFIX + '绩效等级_L3', 'C', 0.95);
    await addRefParam(page, PREFIX + corpName, '平均');

    //K2 板块层：两系数相乘（选项小数系数已在指标定义承载）
    await selectTreeNode(page, 'K2板块层');
    await setPanelWeight(page, 0);
    await addUnit(page, { name: '上级评', key: 'u_k2', weight: 100, typeLabel: '直属上级' });
    await attachIndicator(page, PREFIX + '经营业绩达成_L3');
    await setGitemWeight(page, PREFIX + '经营业绩达成_L3', 50);
    await attachIndicator(page, PREFIX + '组织绩效档位_L3');
    await setGitemWeight(page, PREFIX + '组织绩效档位_L3', 50);
    await setItemAggrFormula(page, `{ind.${PREFIX}l3_hc_k2a}*{ind.${PREFIX}l3_hc_k2b}`);

    //根公式：K1(case_range 参数区间映射)×K2×K3 连乘
    await selectTreeNode(page, '总分');
    await setGroupFormula(page,
      `case_range({param.${PREFIX + corpKey}},0,0.9,0.95,1,1)*{grp.k2.total}*{grp.k3.total}`);

    //发布前校验：零错误
    await runValidation(page);
    const summary = await validationSummary(page);
    expect(summary).toContain('未发现错误');
  });
});
