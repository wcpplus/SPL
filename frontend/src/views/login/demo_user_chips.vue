<template>
  <div class="demo-users-chip-panel" v-if="users.length > 0">
    <div class="demo-chip-title">
      <el-icon>
        <UserFilled />
      </el-icon>
      <span>演示账户</span>
    </div>
    <div class="demo-chip-list">
      <div class="demo-user-chip" v-for="(u, idx) in users" :key="idx"
        @click="emit('pick', u)"
        :title="u.desc ? `${u.desc}（登录名：${u.loginname}）· 点击一键登录` : `${u.loginname} · 点击一键登录`">
        <img class="demo-chip-avatar" :src="u.photo" :alt="u.loginname" />
        <span class="demo-chip-name">{{ u.desc || u.loginname }}</span>
      </div>
    </div>
  </div>
</template>
<script setup lang="ts">
import { UserFilled } from '@element-plus/icons-vue';

/** 演示账户条目（由登录页解析参数 farm2.config.sys.login.demo.users 得到） */
export interface DemoUser {
  loginname: string;
  password: string;
  desc: string;
  /**头像 URL（按用户 photoid 异步解析，初始为默认图） */
  photo: string;
}

defineProps<{ users: DemoUser[] }>();
const emit = defineEmits<{
  (e: 'pick', user: DemoUser): void;
}>();
</script>
<style scoped>
/* 登录框内：演示账户快捷入口（紧凑小胶囊，PC 与移动端共用） */
.demo-users-chip-panel {
  margin-top: 24px;
  padding-top: 16px;
  border-top: 1px solid #eee; /* 与登录框底部版本栏分隔线同款 */
}

.demo-chip-title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  font-weight: 600;
  color: #7c8db5;
  margin-bottom: 10px;
}

.demo-chip-title .el-icon {
  font-size: 15px;
  color: var(--el-color-primary);
}

.demo-chip-list {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.demo-user-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  max-width: 100%;
  padding: 3px 12px 3px 3px;
  border-radius: 999px;
  background: rgba(64, 128, 255, 0.08);
  border: 1px solid rgba(64, 128, 255, 0.2);
  cursor: pointer;
  transition: all 0.2s ease;
}

.demo-user-chip:hover {
  background: #fff;
  border-color: var(--el-color-primary);
  box-shadow: 0 4px 12px rgba(64, 128, 255, 0.22);
  transform: translateY(-1px);
}

.demo-chip-avatar {
  flex-shrink: 0;
  width: 24px;
  height: 24px;
  border-radius: 50%;
  object-fit: cover;
  display: block;
  background: #f0f3fa;
}

.demo-chip-name {
  font-size: 13px;
  color: #25396f;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
</style>
