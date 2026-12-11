<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { useI18n } from 'vue-i18n';
import { ElMessage } from 'element-plus';
import { Loading, CircleCheckFilled, CircleCloseFilled } from '@element-plus/icons-vue';
import { useUserStore } from '@/stores/modules/user';
import { i18n } from '@/locales';

const { t } = useI18n();
const route = useRoute();
const router = useRouter();
const userStore = useUserStore();

const status = ref<'loading' | 'success' | 'error'>('loading');
const message = ref(t('sso.wechatProcessing'));

/** 识别"无机构归属"业务错误（auth 返回 403 + WECHAT_NO_ORG 前缀）。 */
function isNoOrgError(error: unknown): boolean {
  const err = error as { response?: { data?: { message?: string } }; message?: string };
  const text = err?.response?.data?.message || err?.message || '';
  return text.startsWith('WECHAT_NO_ORG');
}

onMounted(async () => {
  const code = route.query.code as string | undefined;
  const state = route.query.state as string | undefined;
  const savedState = sessionStorage.getItem('wechat_qr_state');
  const savedRedirect = sessionStorage.getItem('wechat_qr_redirect') || '/home';
  sessionStorage.removeItem('wechat_qr_state');
  sessionStorage.removeItem('wechat_qr_redirect');

  if (!code || !state) {
    status.value = 'error';
    message.value = t('sso.wechatMissingCode');
    ElMessage.error(message.value);
    router.replace({ name: 'Login' });
    return;
  }
  if (!savedState || savedState !== state) {
    status.value = 'error';
    message.value = t('sso.wechatStateMismatch');
    ElMessage.error(message.value);
    router.replace({ name: 'Login' });
    return;
  }
  try {
    await userStore.wechatQrLogin(code);
    status.value = 'success';
    message.value = t('sso.wechatSuccess');
    router.replace(savedRedirect);
  } catch (error) {
    if (isNoOrgError(error)) {
      ElMessage.warning(i18n.global.t('login.wechatNoOrg'));
    } else {
      ElMessage.error(t('sso.wechatFailed'));
    }
    router.replace({ name: 'Login' });
  }
});
</script>

<template>
  <div class="wechat-callback">
    <el-card class="callback-card" shadow="always">
      <div class="callback-content">
        <el-icon v-if="status === 'loading'" class="is-loading callback-icon" :size="36">
          <Loading />
        </el-icon>
        <el-icon v-else-if="status === 'success'" class="callback-icon success" :size="36">
          <CircleCheckFilled />
        </el-icon>
        <el-icon v-else class="callback-icon error" :size="36">
          <CircleCloseFilled />
        </el-icon>
        <p>{{ message }}</p>
      </div>
    </el-card>
  </div>
</template>

<style scoped>
.wechat-callback {
  display: flex;
  justify-content: center;
  align-items: center;
  min-height: 100vh;
  background: linear-gradient(135deg, #eef2f7 0%, #dce8fb 100%);
}
.callback-card {
  width: 420px;
  border-radius: 14px;
  border: none;
}
.callback-content {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 16px;
  padding: 32px 0;
  color: #606266;
}
.callback-icon {
  color: #409eff;
}
.callback-icon.success {
  color: #67c23a;
}
.callback-icon.error {
  color: #f56c6c;
}
</style>
