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
 * L3-⑥ 高校教师（07 号套，业绩点达标制）：不定档+指标级换算公式。
 * 年度 NOGRADE（按点核拨）；教学/科研两评价组各 50；
 * 当量课时数字指标 SCOREFORMULA=课时/100（100 课时=1 点）；科研点同理；校验零错误。
 */
test.describe('L3 高校业绩点真实录入', () => {
  const name = '高校业绩点_L3';
  const prokey = 'l3_univ';

  test.beforeEach(async ({ page }) => {
    await uiLogin(page);
    await teardownE2E(page);
  });

  test.afterEach(async ({ page }) => {
    await teardownE2E(page);
  });

  test('两评价组+当量课时换算公式，校验零错误', async ({ page }) => {
    await seedIndicator(page, {
      indkey: 'l3_univ_teach', name: '教学工作量_L3',
      values: [{ valuekey: 'hours', name: '当量课时', valuetype: '3', scale: 1 }],
      scoreformula: `{grp.unit.item.${PREFIX}l3_univ_teach.hours}/100`,
    });
    await seedIndicator(page, {
      indkey: 'l3_univ_research', name: '科研业绩点_L3',
      values: [{ valuekey: 'pts', name: '科研点', valuetype: '3', scale: 2 }],
      scoreformula: `{grp.unit.item.${PREFIX}l3_univ_research.pts}`,
    });

    //建项目（年度不定档——创建默认即不定档）并进设计页
    await createProject(page, { name, prokey, cycleLabel: '年度' });

    for (const [gname, gkey, ind] of [
      ['教学工作', 'g_teach', '教学工作量_L3'],
      ['科研工作', 'g_res', '科研业绩点_L3'],
    ] as const) {
      await selectTreeNode(page, '总分');
      await addEvalGroup(page, gname, gkey);
      await selectTreeNode(page, gname);
      await setPanelWeight(page, 50);
      await addUnit(page, { name: '院系评', key: 'u_' + gkey, weight: 100, typeLabel: '直属上级' });
      await attachIndicator(page, PREFIX + ind);
      await setGitemWeight(page, PREFIX + ind, 100);
    }

    await runValidation(page);
    expect(await validationSummary(page)).toContain('未发现错误');
  });
});
