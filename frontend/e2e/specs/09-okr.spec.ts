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
 * L3-⑨ OKR（13 号套，季度滚动不定档）：O 聚合承载+KR 0~1 数字指标。
 * 季度 NOGRADE；三个 O 评价组（不等权 40/30/30），各挂 2 个 KR 数字指标（0~1，scale 2）
 * 权重 50/50 按权重合计；单元=本人自评（OKR 自评文化）；校验零错误。
 */
test.describe('L3 OKR 季度滚动真实录入', () => {
  const name = 'OKR季度_L3';
  const prokey = 'l3_okr';

  test.beforeEach(async ({ page }) => {
    await uiLogin(page);
    await teardownE2E(page);
  });

  test.afterEach(async ({ page }) => {
    await teardownE2E(page);
  });

  test('三 O 六 KR 均权结构，校验零错误', async ({ page }) => {
    const krs: [string, string][] = [
      ['growth', '获客增长'], ['retain', '留存提升'],
      ['convert', '转化提效'], ['deliver', '履约提速'],
      ['nps', 'NPS 改善'], ['cost', '成本压降'],
    ];
    for (const [key, kr] of krs) {
      await seedIndicator(page, {
        indkey: 'l3_okr_' + key,
        name: kr + '_L3',
        values: [{ valuekey: 'progress', name: '进度值', valuetype: '3', scale: 2 }],
      });
    }

    //建项目（季度不定档——创建默认即不定档+季度）并进设计页
    await createProject(page, { name, prokey });

    const objectives: [string, string, number, string[]][] = [
      ['O1 增长', 'g_o1', 40, ['获客增长_L3', '留存提升_L3']],
      ['O2 效率', 'g_o2', 30, ['转化提效_L3', '履约提速_L3']],
      ['O3 体验', 'g_o3', 30, ['NPS 改善_L3', '成本压降_L3']],
    ];
    for (const [oname, okey, weight, inds] of objectives) {
      await selectTreeNode(page, '总分');
      await addEvalGroup(page, oname, okey);
      await selectTreeNode(page, oname);
      await setPanelWeight(page, weight);
      await addUnit(page, { name: '自评', key: 'u_' + okey.replace('g_', ''), weight: 100, typeLabel: '本人' });
      for (const ind of inds) {
        await attachIndicator(page, PREFIX + ind);
        await setGitemWeight(page, PREFIX + ind, 50);
      }
    }

    await runValidation(page);
    expect(await validationSummary(page)).toContain('未发现错误');
  });
});
