import { test, expect } from '@playwright/test';
import { uiLogin } from '../helpers/auth';
import { seedIndicator, teardownE2E } from '../helpers/api';
import {
  createProject, addEvalGroup, selectTreeNode, setPanelWeight,
  addUnit, attachIndicator, setGitemWeight, setGitemTarget,
  runValidation, validationSummary,
} from '../helpers/ui';
import { PREFIX } from '../helpers/env';

/**
 * L3-⑭ 三级公立医院（05 号套，55 项指标库抽样）：比率指标（分子/分母相除）+定性选项。
 * 年度四档；医疗质量/运行效率/持续发展三评价组（监测指标抽样每组建 1~2 个）；
 * 比率指标=分子分母双数字值+SCOREFORMULA 相除（如床位使用率=占用/编制）；
 * 定性指标（电子病历分级）=选项；单元=科室+职能；校验零错误。
 * （三层分类树/推送取数=指标库治理与 P4，不在本轮 UI 范围）
 */
test.describe('L3 公立医院指标抽样真实录入', () => {
  const name = '公立医院年度_L3';
  const prokey = 'l3_hosp';

  test.beforeEach(async ({ page }) => {
    await uiLogin(page);
    await teardownE2E(page);
  });

  test.afterEach(async ({ page }) => {
    await teardownE2E(page);
  });

  test('比率公式+定性选项，校验零错误', async ({ page }) => {
    await seedIndicator(page, {
      indkey: 'l3_hosp_bed', name: '床位使用率_L3',
      values: [
        { valuekey: 'used', name: '占用床日', valuetype: '3', scale: 0 },
        { valuekey: 'planned', name: '编制床日', valuetype: '3', scale: 0 },
      ],
      //valuekey 不能用 total（撞公式变量保留词）
      scoreformula: `100*{grp.unit.item.${PREFIX}l3_hosp_bed.used}/{grp.unit.item.${PREFIX}l3_hosp_bed.planned}`,
    });
    await seedIndicator(page, {
      indkey: 'l3_hosp_avg', name: '平均住院日_L3',
      values: [
        { valuekey: 'days', name: '总占用床日', valuetype: '3', scale: 0 },
        { valuekey: 'cases', name: '出院人次', valuetype: '3', scale: 0 },
      ],
      scoreformula: `{grp.unit.item.${PREFIX}l3_hosp_avg.days}/{grp.unit.item.${PREFIX}l3_hosp_avg.cases}`,
    });
    await seedIndicator(page, {
      indkey: 'l3_hosp_emr', name: '电子病历分级_L3',
      values: [{
        valuekey: 'vc', name: '级别', valuetype: '11', scale: 2,
        options: [
          { label: '4 级及以上', value: 'opt_aaaaaaaa', score: 100 },
          { label: '3 级', value: 'opt_bbbbbbbb', score: 80 },
          { label: '2 级及以下', value: 'opt_cccccccc', score: 50 },
        ],
      }],
    });
    await seedIndicator(page, {
      indkey: 'l3_hosp_cmi', name: 'CMI 病例组合指数_L3',
      values: [{ valuekey: 'vn', name: 'CMI 值', valuetype: '3', scale: 2 }],
    });

    //建项目（年度四档线）并进设计页
    await createProject(page, {
      name, prokey, cycleLabel: '年度',
      grades: [{ min: 90 }, { min: 80, max: 90 }, { min: 70, max: 80 }, { max: 70 }],
    });

    //医疗质量 40：床位使用率（比率）+平均住院日（比率）
    await addEvalGroup(page, '医疗质量', 'g_qual');
    await selectTreeNode(page, '医疗质量');
    await setPanelWeight(page, 40);
    await addUnit(page, { name: '质控科评', key: 'u_q', weight: 100, typeLabel: '直属上级' });
    await attachIndicator(page, PREFIX + '床位使用率_L3');
    await setGitemWeight(page, PREFIX + '床位使用率_L3', 50);
    await attachIndicator(page, PREFIX + '平均住院日_L3');
    await setGitemWeight(page, PREFIX + '平均住院日_L3', 50);

    //运行效率 30：CMI+目标值
    await selectTreeNode(page, '总分');
    await addEvalGroup(page, '运行效率', 'g_eff');
    await selectTreeNode(page, '运行效率');
    await setPanelWeight(page, 30);
    await addUnit(page, { name: '运营科评', key: 'u_e', weight: 100, typeLabel: '直属上级' });
    await attachIndicator(page, PREFIX + 'CMI 病例组合指数_L3');
    await setGitemWeight(page, PREFIX + 'CMI 病例组合指数_L3', 100);
    await setGitemTarget(page, PREFIX + 'CMI 病例组合指数_L3', 'CMI 值',
      { base: 0.8, target: 1, stretch: 1.2 });

    //持续发展 30：电子病历分级（定性选项）
    await selectTreeNode(page, '总分');
    await addEvalGroup(page, '持续发展', 'g_dev');
    await selectTreeNode(page, '持续发展');
    await setPanelWeight(page, 30);
    await addUnit(page, { name: '信息科评', key: 'u_d', weight: 100, typeLabel: '直属上级' });
    await attachIndicator(page, PREFIX + '电子病历分级_L3');
    await setGitemWeight(page, PREFIX + '电子病历分级_L3', 100);

    await runValidation(page);
    expect(await validationSummary(page)).toContain('未发现错误');
  });
});
