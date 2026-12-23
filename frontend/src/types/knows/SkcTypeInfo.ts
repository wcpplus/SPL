/**
 * 封装分类信息（包含分类下知识数量信息）
 */
export interface SkcTypeInfo {
  typeId?: string;
  parentId?: string;
  name?: string;
  knowNum?: number; //当前分类下知识（模式1时含子分类总数）
  directKnowNum?: number; //本分类直接知识数（不含子分类，数据库口径），空态判断用
  moreKnow?: boolean; //是否子分类有更多知识
  knows?:Array<{title:string,knowId:string,model:string;etime:string}>;//分类下的一些知识
}
