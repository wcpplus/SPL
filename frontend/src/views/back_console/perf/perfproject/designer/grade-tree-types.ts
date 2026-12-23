/**
 * 分档树 el-tree 视图包装（宿主 perfgrade_rule_win 构建，节点件
 * perf_grade_tree_node 消费）——两组件共享同一类型，避免名义类型不兼容。
 */
import type { DraftGradeNode, GradeBranch } from '../utils/perfproject';

export type GradeKind = 'score' | 'rank' | 'condition';
export type GradeContentType = 'leaf' | GradeKind;

export interface GradeTreeUnit {
  key: string;
  branch: GradeBranch;
  /**本行分支类型（=所属组类型，同层唯一）*/
  kind: GradeKind;
  /**所属组（根组=tree[0]；嵌套组=某分支的 node 规则节点）——宿主结构操作定位用，节点行不消费*/
  owner: DraftGradeNode;
  first: boolean;
  last: boolean;
  children: GradeTreeUnit[];
}
