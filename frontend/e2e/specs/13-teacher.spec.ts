import { test, expect } from '@playwright/test';
import { uiLogin } from '../helpers/auth';
import { seedIndicator, teardownE2E } from '../helpers/api';
import {
  createProject, addEvalGroup, selectTreeNode, setPanelWeight,
  addUnit, attachIndicator, setGitemWeight, setGitemVeto,
  runValidation, validationSummary,
  openRaterGroups, createRaterGroup, closeRaterGroups,
} from '../helpers/ui';
import { PREFIX } from '../helpers/env';

/**
 * L3-⑬ 义务教育教师（04 号套，师德一票否决+多主体）：指定人单元+否决。
 * 年度 NOGRADE（地方自配等次）；师德/教育教学/班主任工作三组（40/40/20）；
 * 师德底线选项"否"→根组 setto(0) 一票否决；考核组评议=指定人；学生家长=数据提取；校验零错误。
 */
test.describe('L3 义教教师师德否决真实录入', () => {
  const name = '义教教师_L3';
  const prokey = 'l3_teach';

  test.beforeEach(async ({ page }) => {
    await uiLogin(page);
    await teardownE2E(page);
  });

  test.afterEach(async ({ page }) => {
    await teardownE2E(page);
  });

  test('师德否决+指定人+数据提取，校验零错误', async ({ page }) => {
    await seedIndicator(page, {
      indkey: 'l3_teach_ethics', name: '师德底线_L3',
      values: [{
        valuekey: 'vc', name: '师德达标', valuetype: '11', scale: 2,
        options: [
          { label: '是', value: 'opt_aaaaaaaa', score: 100 },
          { label: '否', value: 'opt_bbbbbbbb', score: 0 },
        ],
      }],
    });
    await seedIndicator(page, {
      indkey: 'l3_teach_edu', name: '教育教学_L3',
      values: [{ valuekey: 'vn', name: '得分', valuetype: '3', scale: 1 }],
    });
    await seedIndicator(page, {
      indkey: 'l3_teach_clazz', name: '班主任工作_L3',
      values: [{ valuekey: 'vn', name: '得分', valuetype: '3', scale: 1 }],
    });

    //建项目（年度不定档——创建默认即不定档）并进设计页
    await createProject(page, { name, prokey, cycleLabel: '年度' });

    //项目级360评价人组（学科组/年级组评议单元引用）
    await openRaterGroups(page);
    await createRaterGroup(page, { name: '学科组评议组_L3' });
    await createRaterGroup(page, { name: '年级组评议组_L3' });
    await closeRaterGroups(page);

    //师德（40）：学科组360评议 + 师德否决（选"否"→总分置 0）
    await addEvalGroup(page, '师德', 'g_ethics');
    await selectTreeNode(page, '师德');
    await setPanelWeight(page, 40);
    await addUnit(page, { name: '本人自评', key: 'u_e_self', weight: 30, typeLabel: '本人' });
    await addUnit(page, {
      name: '学科组评议', key: 'u_e_peer', weight: 70, typeLabel: '360评价组',
      raterGroupName: '学科组评议组_L3',
      aggrLabel: '去极值平均', trimN: 1, failsafeLabel: '跳过该单元',
    });
    await attachIndicator(page, PREFIX + '师德底线_L3');
    await setGitemWeight(page, PREFIX + '师德底线_L3', 100);
    await setGitemVeto(page, PREFIX + '师德底线_L3', {
      valueName: '师德达标', optLabel: '否', action: 'setto', scopeText: '总分（总分）', value: 0,
    });

    //教育教学（40）：考核组评议=指定人 + 学生家长=数据提取
    await selectTreeNode(page, '总分');
    await addEvalGroup(page, '教育教学', 'g_edu');
    await selectTreeNode(page, '教育教学');
    await setPanelWeight(page, 40);
    await addUnit(page, {
      name: '考核组评议', key: 'u_edu_panel', weight: 70, typeLabel: '指定人',
      pickUsers: ['user003'],
    });
    await addUnit(page, {
      name: '学生家长评', key: 'u_edu_ext', weight: 30, typeLabel: '数据提取',
      sourceName: '家长满意度问卷', failsafeLabel: '跳过该单元',
    });
    await attachIndicator(page, PREFIX + '教育教学_L3');
    await setGitemWeight(page, PREFIX + '教育教学_L3', 100);

    //班主任工作（20）：年级组360评议
    await selectTreeNode(page, '总分');
    await addEvalGroup(page, '班主任工作', 'g_clazz');
    await selectTreeNode(page, '班主任工作');
    await setPanelWeight(page, 20);
    await addUnit(page, {
      name: '年级组评议', key: 'u_c_peer', weight: 100, typeLabel: '360评价组',
      raterGroupName: '年级组评议组_L3',
      aggrLabel: '去极值平均', trimN: 1, failsafeLabel: '跳过该单元',
    });
    await attachIndicator(page, PREFIX + '班主任工作_L3');
    await setGitemWeight(page, PREFIX + '班主任工作_L3', 100);

    await runValidation(page);
    expect(await validationSummary(page)).toContain('未发现错误');
  });
});
