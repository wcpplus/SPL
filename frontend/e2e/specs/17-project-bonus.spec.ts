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
 * L3-⑰ 工程项目奖金（16 号套，不定期+评分调点+保底+多角色结项）。
 * 周期=不定期 NOGRADE（按单结算）；三评价组：
 * 施工管理奖金（造价指标+公式 造价*0.015+max 保底 3000）、销售带单奖金（合同额×1%）、
 * 结项评分（多角色：工程总经理/工程总监/设计师指定人+客户数据提取）；校验零错误。
 */
test.describe('L3 工程项目奖金真实录入', () => {
  const name = '工程项目奖金_L3';
  const prokey = 'l3_eng';

  test.beforeEach(async ({ page }) => {
    await uiLogin(page);
    await teardownE2E(page);
  });

  test.afterEach(async ({ page }) => {
    await teardownE2E(page);
  });

  test('不定期+造价公式+保底+多角色结项，校验零错误', async ({ page }) => {
    const P = PREFIX + 'l3_eng_';
    await seedIndicator(page, {
      indkey: 'l3_eng_cost', name: '不含税工程总造价_L3',
      values: [{ valuekey: 'vn', name: '造价额', valuetype: '3', scale: 2 }],
      //标准工艺 1.5%，保底 3000（max 保底在白名单）
      scoreformula: `max({grp.unit.item.${P}cost.vn}*0.015,3000)`,
    });
    await seedIndicator(page, {
      indkey: 'l3_eng_contract', name: '销售带单合同额_L3',
      values: [{ valuekey: 'vn', name: '合同额', valuetype: '3', scale: 2 }],
      scoreformula: `{grp.unit.item.${P}contract.vn}*0.01`,
    });
    await seedIndicator(page, {
      indkey: 'l3_eng_score', name: '结项综合评分_L3',
      values: [{ valuekey: 'vn', name: '评分', valuetype: '3', scale: 1 }],
      //标准每低 5 分降 0.1 点（floor 不在白名单，走 case_range 分段）
      scoreformula: `case_range({grp.unit.item.${P}score.vn},0.6,80,0.7,85,0.8,90,0.9,95,1)`,
    });

    //建项目（不定期·不定档——周期在周期定义窗设，不定档=创建默认）并进设计页
    await createProject(page, { name, prokey, cycleLabel: '不定期' });

    //施工管理奖金组：造价公式+保底
    await addEvalGroup(page, '施工管理奖金', 'g_build');
    await selectTreeNode(page, '施工管理奖金');
    await setPanelWeight(page, 60);
    await addUnit(page, { name: '成本核算评', key: 'u_b', weight: 100, typeLabel: '直属上级' });
    await attachIndicator(page, PREFIX + '不含税工程总造价_L3');
    await setGitemWeight(page, PREFIX + '不含税工程总造价_L3', 100);

    //销售带单奖金组：合同额×1%
    await selectTreeNode(page, '总分');
    await addEvalGroup(page, '销售带单奖金', 'g_sales');
    await selectTreeNode(page, '销售带单奖金');
    await setPanelWeight(page, 20);
    await addUnit(page, { name: '销售总监评', key: 'u_s', weight: 100, typeLabel: '直属上级' });
    await attachIndicator(page, PREFIX + '销售带单合同额_L3');
    await setGitemWeight(page, PREFIX + '销售带单合同额_L3', 100);

    //结项评分组：多角色（指定人×3 + 客户数据提取）
    await selectTreeNode(page, '总分');
    await addEvalGroup(page, '结项评分', 'g_final');
    await selectTreeNode(page, '结项评分');
    await setPanelWeight(page, 20);
    await addUnit(page, { name: '工程总经理', key: 'u_f1', weight: 30, typeLabel: '指定人', pickUsers: ['user001'] });
    await addUnit(page, { name: '工程总监', key: 'u_f2', weight: 30, typeLabel: '指定人', pickUsers: ['user004'] });
    await addUnit(page, { name: '设计师', key: 'u_f3', weight: 15, typeLabel: '指定人', pickUsers: ['user005'] });
    await addUnit(page, {
      name: '客户满意度', key: 'u_f4', weight: 25, typeLabel: '数据提取',
      sourceName: '业主结项满意度问卷', failsafeLabel: '跳过该单元',
    });
    await attachIndicator(page, PREFIX + '结项综合评分_L3');
    await setGitemWeight(page, PREFIX + '结项综合评分_L3', 100);

    await runValidation(page);
    expect(await validationSummary(page)).toContain('未发现错误');
  });
});
