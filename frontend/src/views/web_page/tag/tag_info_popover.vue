<template>
  <el-popover trigger="click" @before-enter="loadTagInfo(tag)" :show-after="10" v-for="tag in (props.tags as [SkcTag])"
    :key="tag.tagkey" placement="bottom" :hide-after="100" :width="200">
    <div class="tagInfoBox">
      <div class="infoBox">
        <span class="title"> {{ tag.name }} </span>
        <span v-if="social.knowNum && social.knowNum > 0">({{ social.knowNum }})</span>
      </div>
      <div class="infoBox" v-if="tag.type || tag.backup_type">
        <el-tag v-if="tag.type == '2' || tag.backup_type == '2'" size="small" type="primary">系统标签</el-tag>
        <el-tag v-if="tag.type == '3' || tag.backup_type == '3'" size="small" type="info">自定义标签</el-tag>
        <div style="float: right;">
          <el-button v-if="social.loaded && (tag.type == '2' || tag.backup_type == '2')" class="skc_button"
            @click="onJoin(tag.tagkey!)" size="small" link round style="padding-bottom: 4px;margin-top: -4px;">
            <img v-if="social.join" src="\icon\collect3.png" style="width: 16px;height: 16px;margin-right: 4px;">
            <img v-if="!social.join" src="\icon\collect4.png" style="width: 16px;height: 16px;margin-right: 4px;">
            收藏</el-button>
        </div>
      </div>
    </div>
    <template #reference>
      <el-tag class="skc_tag" :size="props.size" :type="farmKnowViewUtils.getTagType(tag.type!)" round>
        <!--
          搜索结果 chip 场景：tag.nameHtml 含后端生成的 <span class='lucene_index'> 关键词 </span> 高亮，
          走 v-html 渲染；其余历史调用方没有 nameHtml 字段，回退到 name 纯文本。
          弹窗正文（上方 tagInfoBox）始终只读 tag.name 纯文本，避免高亮侵入二级面板。
        -->
        <span v-if="tag.nameHtml" v-html="tag.nameHtml"></span>
        <span v-else>{{ tag.name }}</span>
      </el-tag>
    </template>
  </el-popover>
</template>
<script setup lang="ts">
import type { SkcTag } from '@/types/knows/SkcTag';
import farmKnowViewUtils from '@/hook/farmKnowViewUtils';
import { reactive } from 'vue';
import notice from '@/components/msg/FarmNotice';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import { useUserInfoStore } from '@/store/useUserInfoStore';
const useUserInfo = useUserInfoStore();
const props = defineProps({
  tags: {
    type: Array<SkcTag>,
    required: true, // 可选
    default: () => [], // 默认值是一个空数组
  },
  size: {
    type: String,
    required: true,
  }, refreshHandle: {
    type: Function,
    required: false,
  }
});
const social = reactive({
  join: false,
  loaded: false,
  knowNum: 0,
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
const onJoin = (tagkey: string) => {
  farm2Request.submit('api/social/join', RequestTypeEnum.post, null, { appId: tagkey, appModel: 'TAG' })
    .then((response: DataResponse) => {
      const isJoin = response.data as boolean;
      social.join = isJoin;
      if (isJoin) {
        notice.bySuccess("已收藏该标签");
      } else {
        notice.byInfo("取消收藏该标签");
      }
      if (props.refreshHandle) {
        props.refreshHandle();
      }
    }).catch((msg: string) => {
      notice.byError(msg);//报错
    });
}
const loadTagInfo = (tag: SkcTag) => {
  social.loaded = false;
  {//加载知识数量
    social.knowNum = 0;
    const id = tag.tagkey ? tag.tagkey : tag.name;
    farm2Request.submit('api/wtag/info', RequestTypeEnum.post, null, { id: id })
      .then((response: DataResponse) => {
        const data = response.data as { num: number, tag: SkcTag };
        if (!tag.tagkey && data.tag) {
          tag.tagkey = data.tag.tagkey;
        }
        if (!tag.type) {
          if (data.tag) {
            tag.backup_type = "2";
          } else {
            tag.backup_type = "3";
          }
        }
        if (useUserInfo.isLogin && (tag.type == "2" || tag.backup_type == "2")) {
          farm2Request.submit('api/social/userjoin', RequestTypeEnum.post, null, { appId: tag.tagkey, appModel: 'TAG' })
            .then((response: DataResponse) => {
              const isJoin = response.data as boolean;
              social.join = isJoin;
              social.loaded = true;
            }).catch((msg: string) => {
              notice.byError(msg);//报错
            });
        } else {
          social.loaded = true;
        }
        social.knowNum = data.num;
      }).catch((msg: string) => {
        notice.byError(msg);//报错
      });
  }

}

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
</script>
<style scoped>
/* 样式可以根据需要添加 */

.skc_tag {
  margin-right: 20px;
  margin-top: 10px;
  cursor: pointer;
}

.skc_tag:hover {
  opacity: 0.7;
}

/* 样式可以根据需要添加 */
.tagInfoBox {
  .infoBox {
    font-size: 13px;
    color: #666666;
    margin-top: 4px;
  }

  .title {
    font-size: 18px;
    color: var(--el-menu-active-color);
  }

  .buttonBox {
    padding: 4px;
    text-align: center;

    .skc_button {
      width: 100%;
      margin-top: 4px;
    }
  }
}
</style>
<style>
/* 非 scoped：搜索结果 chip 走 v-html 渲染时也走全局规则，与 search_result / search_min_box 等页面保持一致。 */
.lucene_index {
  color: var(--el-color-danger);
}
</style>
