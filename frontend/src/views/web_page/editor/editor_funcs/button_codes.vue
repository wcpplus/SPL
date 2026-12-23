<template>
  <el-dropdown>
    <el-button title="行内代码" type="info" plain @click="setPublicShortButtons();">C</el-button>
    <template #dropdown>
      <el-dropdown-menu>
        <el-dropdown-item v-for="button, index in buttons" :icon="button.icon" :key="index" @click="() => {
          setPublicShortButtons();
          if (button.func) {
            button.func();
          }
        }">{{
          button.title
        }}</el-dropdown-item>
      </el-dropdown-menu>
    </template>
  </el-dropdown>
</template>
<script setup lang="ts">
import { Editor } from "@tiptap/vue-3";
import type { ShortButton } from "../../know/types/shortButton";
import { reactive } from "vue";
const props = defineProps({
  editor: {
    type: Editor,
    required: true,
  },
  setShortButtons: {
    type: Function,
    required: false
  }
});

const buttons: Array<ShortButton> = reactive([{
  title: '行内代码',
  func: () => {
    props.editor!.chain().focus().toggleCode().run();
  }, icon: 'SemiSelect'
}, {
  title: '代码块',
  func: () => {
    props.editor!.chain().focus().setCodeBlock().run();
  }, icon: 'Fold'
}]);

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
/**
 * 设置快捷菜单（如果有得话）
 */
const setPublicShortButtons = () => {
  if (props.setShortButtons) {
    props.setShortButtons(buttons)
  }
}

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
</script>
<style scoped>
/* 样式可以根据需要添加 */
.editor-button-bar .el-button {
  width: 42px;
  height: 42px;
  margin: 1px;
  border-color: #f4f4f5;
}

.editor-button-bar .el-dropdown {
  border: 0px solid #f4f4f5;
}
</style>
