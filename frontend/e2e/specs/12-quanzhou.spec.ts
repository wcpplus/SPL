import { test, expect } from '@playwright/test';
import { uiLogin } from '../helpers/auth';
import { seedIndicator, teardownE2E } from '../helpers/api';
import {
  createProject, addEvalGroup, selectTreeNode, setPanelWeight,
  addUnit, attachIndicator, setGitemWeight, setGitemVeto,
  runValidation, validationSummary,
} from '../helpers/ui';
import { PREFIX } from '../helpers/env';

/**
 * L3-⑫ 泉州市直政府（03 号套，组织绩效个人型退化）：数值触发跨级加减分。
 * 年度四档；目标考评(70：职能 80+行政 20 两指标)+公众评议(30：数据提取=统计局调查)；
 * 正向激励（number 触发 add +2）/察访核验（option 触发 add −2）作用域=根组；校验零错误。
 * （机构对象/加减分封顶/三规则叠加=P3/P5）
 */
test.describe('L3 泉州目标考评真实录入', () => {
  const name = '泉州目标考评_L3';
  const prokey = 'l3_qz';

  test.beforeEach(async ({ page }) => {
    await uiLogin(page);
    await teardownE2E(page);
  });

  test.afterEach(async ({ page }) => {
    await teardownE2E(page);
  });

  test('双组+数据提取+数值触发加减分，校验零错误', async ({ page }) => {
    await seedIndicator(page, {
      indkey: 'l3_qz_fn', name: '职能工作_L3',
      values: [{
        valuekey: 'vc', name: '完成态', valuetype: '11', scale: 2,
        options: [
          { label: '超额完成', value: 'opt_aaaaaaaa', score: 110 },
          { label: '完成', value: 'opt_bbbbbbbb', score: 100 },
          { label: '未完成', value: 'opt_cccccccc', score: 60 },
        ],
      }],
    });
    await seedIndicator(page, {
      indkey: 'l3_qz_adm', name: '行政能力_L3',
      values: [{ valuekey: 'vn', name: '得分', valuetype: '3', scale: 1 }],
    });
    await seedIndicator(page, {
      indkey: 'l3_qz_bonus', name: '正向激励_L3',
      values: [{ valuekey: 'vn', name: '加分数', valuetype: '3', scale: 1 }],
    });
    await seedIndicator(page, {
      indkey: 'l3_qz_penalty', name: '察访核验_L3',
      values: [{
        valuekey: 'vc', name: '核验结果', valuetype: '11', scale: 2,
        options: [
          { label: '发现问题', value: 'opt_aaaaaaaa', score: 0 },
          { label: '未发现', value: 'opt_bbbbbbbb', score: 0 },
        ],
      }],
    });
    await seedIndicator(page, {
      indkey: 'l3_qz_public', name: '公众满意度_L3',
      values: [{ valuekey: 'vn', name: '满意度得分', valuetype: '3', scale: 1 }],
    });

    //建项目（年度四档线）并进设计页
    await createProject(page, {
      name, prokey, cycleLabel: '年度',
      grades: [{ min: 90 }, { min: 75, max: 90 }, { min: 60, max: 75 }, { max: 60 }],
    });

    //目标考评 70：职能 80+行政 20
    await addEvalGroup(page, '目标考评', 'g_target');
    await selectTreeNode(page, '目标考评');
    await setPanelWeight(page, 70);
    await addUnit(page, { name: '自评', key: 'u_t_self', weight: 30, typeLabel: '本人' });
    await addUnit(page, { name: '考核办评', key: 'u_t_mgr', weight: 70, typeLabel: '直属上级' });
    await attachIndicator(page, PREFIX + '职能工作_L3');
    await setGitemWeight(page, PREFIX + '职能工作_L3', 80);
    await attachIndicator(page, PREFIX + '行政能力_L3');
    await setGitemWeight(page, PREFIX + '行政能力_L3', 20);
    //正向激励（number≥1 触发 加 2 分）+ 察访核验（option 触发 加 −2 分），作用域=根组
    await attachIndicator(page, PREFIX + '正向激励_L3');
    await setGitemWeight(page, PREFIX + '正向激励_L3', 0);
    await setGitemVeto(page, PREFIX + '正向激励_L3', {
      valueName: '加分数', rangeMin: 1, action: 'add', scopeText: '总分（总分）', value: 2,
    });
    await attachIndicator(page, PREFIX + '察访核验_L3');
    await setGitemWeight(page, PREFIX + '察访核验_L3', 0);
    await setGitemVeto(page, PREFIX + '察访核验_L3', {
      valueName: '核验结果', optLabel: '发现问题', action: 'add', scopeText: '总分（总分）', value: -2,
    });

    //公众评议 30：数据提取（市统计局调查）
    await selectTreeNode(page, '总分');
    await addEvalGroup(page, '公众评议', 'g_public');
    await selectTreeNode(page, '公众评议');
    await setPanelWeight(page, 30);
    await addUnit(page, {
      name: '公众满意度调查', key: 'u_pub_ext', weight: 100, typeLabel: '数据提取',
      sourceName: '市统计局入户调查', failsafeLabel: '跳过该单元',
    });
    //E1 要求评价组至少 1 挂接：问卷组也挂数字指标承载得分（纯问卷组是否放宽待拍板）
    await attachIndicator(page, PREFIX + '公众满意度_L3');
    await setGitemWeight(page, PREFIX + '公众满意度_L3', 100);

    await runValidation(page);
    expect(await validationSummary(page)).toContain('未发现错误');
  });
});
