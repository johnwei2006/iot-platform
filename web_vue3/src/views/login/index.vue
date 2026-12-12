<script setup lang="ts">
import { onUnmounted, reactive, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { useI18n } from 'vue-i18n';
import { ElMessage, type FormInstance, type FormRules } from 'element-plus';
import { User, Lock, View, Hide, CircleClose, Refresh } from '@element-plus/icons-vue';
import { useUserStore } from '@/stores/modules/user';
import { wechatQrCode, wechatQrPoll, type WechatQrLoginCode } from '@/api/system/auth';
import type { LoginPayload } from '@/types';

const { t } = useI18n();
const router = useRouter();
const route = useRoute();
const userStore = useUserStore();

/** 只接受站内绝对路径；/login 或异常值回退首页，避免登录后停在登录页。 */
function safeRedirect(): string {
  const raw = route.query.redirect;
  const value = Array.isArray(raw) ? raw[0] : raw;
  if (typeof value !== 'string' || !value.startsWith('/') || value.startsWith('//') || value === '/login') {
    return '/home';
  }
  return value;
}

async function navigateAfterLogin(): Promise<void> {
  try {
    await router.push(safeRedirect());
  } catch (error) {
    console.error('login navigation failed, fallback to /home:', error);
    try {
      await router.push('/home');
    } catch (fallbackError) {
      console.error('fallback navigation failed, reloading /home:', fallbackError);
      window.location.assign('/home');
    }
  }
}

// 统一登录页地址；留空则不展示 SSO 入口（后端 web 客户端 redirectUri 需与本页一致）
const ssoLoginUrl = import.meta.env.VITE_APP_SSO_LOGIN_URL || '';
const handleSsoLogin = () => {
  if (!ssoLoginUrl) return;
  const redirectUri = `${window.location.origin}${import.meta.env.BASE_URL}sso/callback`;
  const url = new URL(ssoLoginUrl, window.location.origin);
  url.searchParams.set('clientId', 'web');
  url.searchParams.set('redirectUri', redirectUri);
  // 透传原始深层链接，登录完成后回调页可跳回
  const redirect = (route.query.redirect as string) || '';
  if (redirect) url.searchParams.set('redirect', redirect);
  window.location.assign(url.toString());
};

const formRef = ref<FormInstance>();
const loading = ref(false);
const passwordVisible = ref(false);
const errorMessage = ref('');
const form = reactive<LoginPayload>({
  username: '',
  password: '',
});

const rules: FormRules<LoginPayload> = {
  username: [{ required: true, message: () => t('login.usernamePlaceholder'), trigger: 'blur' }],
  password: [{ required: true, message: () => t('login.passwordPlaceholder'), trigger: 'blur' }],
};

const handleSubmit = async () => {
  if (!formRef.value) return;
  await formRef.value.validate(async (valid) => {
    if (!valid) return;
    errorMessage.value = '';
    loading.value = true;
    try {
      await userStore.login(form);
      ElMessage.success(t('login.loginSuccess'));
      await navigateAfterLogin();
    } catch (error) {
      const err = error as { response?: { status?: number; data?: { code?: number } }; message?: string };
      const status = err.response?.status ?? err.response?.data?.code;
      errorMessage.value = status === 401
        ? t('login.invalidCredentials')
        : err.message || t('login.loginFailed');
    } finally {
      loading.value = false;
    }
  });
};

/**
 * 微信扫码登录（小程序码方式）：弹窗展示后端生成的小程序码并轮询确认状态。
 * 用户微信扫码 → 小程序内确认 → CONFIRMED 后端签发令牌 → 本端落地会话跳转。
 */
const POLL_INTERVAL_MS = 2000;
const wechatDialogVisible = ref(false);
const wechatLoading = ref(false);
const wechatQr = ref<WechatQrLoginCode | null>(null);
const wechatStatus = ref<'loading' | 'waiting' | 'expired'>('loading');
let wechatPollTimer: ReturnType<typeof setInterval> | null = null;

function stopWechatPolling(): void {
  if (wechatPollTimer) {
    clearInterval(wechatPollTimer);
    wechatPollTimer = null;
  }
}

async function finishWechatLogin(): Promise<void> {
  stopWechatPolling();
  wechatDialogVisible.value = false;
  await navigateAfterLogin();
}

async function pollWechatStatus(): Promise<void> {
  if (!wechatQr.value) return;
  try {
    const result = await wechatQrPoll(wechatQr.value.ticket);
    if (result.status === 'CONFIRMED' && result.token) {
      userStore.applyTokens(result.token);
      ElMessage.success(t('login.loginSuccess'));
      await finishWechatLogin();
    } else if (result.status === 'NO_ORG') {
      stopWechatPolling();
      wechatDialogVisible.value = false;
      ElMessage.warning(t('login.wechatNoOrg'));
    } else if (result.status === 'EXPIRED') {
      stopWechatPolling();
      wechatStatus.value = 'expired';
    }
  } catch (error) {
    // 轮询瞬时失败静默重试，避免网络抖动打断流程
    console.warn('wechat qr poll failed:', error);
  }
}

async function loadWechatQrCode(): Promise<void> {
  stopWechatPolling();
  wechatStatus.value = 'loading';
  wechatQr.value = null;
  try {
    wechatQr.value = await wechatQrCode();
    wechatStatus.value = 'waiting';
    wechatPollTimer = setInterval(pollWechatStatus, POLL_INTERVAL_MS);
  } catch (error) {
    wechatStatus.value = 'expired';
    ElMessage.error((error as Error).message || t('login.wechatQrFailed'));
  }
}

const handleWechatLogin = async () => {
  errorMessage.value = '';
  wechatLoading.value = true;
  wechatDialogVisible.value = true;
  try {
    await loadWechatQrCode();
  } finally {
    wechatLoading.value = false;
  }
};

const handleWechatDialogClose = (): void => {
  stopWechatPolling();
};

onUnmounted(stopWechatPolling);
</script>

<template>
  <div class="login">
    <el-card class="login-card" shadow="always">
      <template #header>
        <div class="login-header">
          <span class="login-title">{{ $t('login.title') }}</span>
          <span class="login-subtitle">{{ $t('login.subtitle') }}</span>
        </div>
      </template>
      <el-alert
        v-if="errorMessage"
        class="login-error"
        :title="errorMessage"
        type="error"
        show-icon
        :closable="false"
        role="alert"
      />
      <el-form ref="formRef" :model="form" :rules="rules" label-width="80px" size="large">
        <el-form-item :label="$t('login.username')" prop="username">
          <el-input
            v-model="form.username"
            :placeholder="$t('login.usernamePlaceholder')"
            :prefix-icon="User"
            @input="errorMessage = ''"
          >
            <template #suffix>
              <el-button
                type="button"
                text
                class="input-action"
                aria-label="clear username"
                @click="form.username = ''; errorMessage = ''"
              >
                <el-icon><CircleClose /></el-icon>
              </el-button>
            </template>
          </el-input>
        </el-form-item>
        <el-form-item :label="$t('login.password')" prop="password">
          <el-input
            v-model="form.password"
            :type="passwordVisible ? 'text' : 'password'"
            :placeholder="$t('login.passwordPlaceholder')"
            :prefix-icon="Lock"
            @input="errorMessage = ''"
          >
            <template #suffix>
              <el-button
                type="button"
                text
                class="input-action"
                :aria-label="passwordVisible ? 'hide password' : 'show password'"
                @click="passwordVisible = !passwordVisible"
              >
                <el-icon><component :is="passwordVisible ? Hide : View" /></el-icon>
              </el-button>
            </template>
          </el-input>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" class="login-btn" :loading="loading" @click="handleSubmit">
            {{ $t('login.submit') }}
          </el-button>
        </el-form-item>
        <el-form-item v-if="ssoLoginUrl">
          <el-button class="sso-btn" @click="handleSsoLogin">{{ $t('login.sso') }}</el-button>
        </el-form-item>
        <el-form-item>
          <el-button class="sso-btn" :loading="wechatLoading" @click="handleWechatLogin">
            {{ $t('login.wechat') }}
          </el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <!-- 微信扫码登录弹窗：展示小程序码，扫码确认后自动登录 -->
    <el-dialog
      v-model="wechatDialogVisible"
      :title="$t('login.wechat')"
      width="360px"
      align-center
      @close="handleWechatDialogClose"
    >
      <div class="wechat-qr">
        <template v-if="wechatQr && wechatStatus !== 'loading'">
          <img
            class="wechat-qr-img"
            :src="`data:image/png;base64,${wechatQr.imageBase64}`"
            :alt="$t('login.wechat')"
          />
        </template>
        <div v-else class="wechat-qr-placeholder">
          <el-icon class="is-loading" :size="32"><Refresh /></el-icon>
        </div>
        <p class="wechat-qr-tip">{{ $t('login.wechatQrTip') }}</p>
        <template v-if="wechatStatus === 'expired'">
          <p class="wechat-qr-expired">{{ $t('login.wechatQrExpired') }}</p>
          <el-button type="primary" plain size="small" @click="loadWechatQrCode">
            {{ $t('login.wechatQrRefresh') }}
          </el-button>
        </template>
      </div>
    </el-dialog>
  </div>
</template>

<style scoped>
.login {
  display: flex;
  justify-content: center;
  align-items: center;
  min-height: 100vh;
  background: linear-gradient(135deg, #eef2f7 0%, #dce8fb 100%);
}
.login-card {
  width: 420px;
  border-radius: 14px;
  border: none;
  box-shadow: 0 12px 40px rgba(31, 45, 61, 0.12);
}
.login-header {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.login-title {
  font-size: 20px;
  font-weight: 600;
  color: #303133;
}
.login-subtitle {
  font-size: 13px;
  font-weight: 400;
  color: #909399;
}
.login-error {
  margin-bottom: 16px;
}
.login-btn {
  width: 100%;
  letter-spacing: 4px;
  border-radius: 8px;
}
.sso-btn {
  width: 100%;
  border-radius: 8px;
}
.wechat-qr {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
}
.wechat-qr-img {
  width: 240px;
  height: 240px;
}
.wechat-qr-placeholder {
  width: 240px;
  height: 240px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #909399;
}
.wechat-qr-tip {
  margin: 0;
  color: #606266;
  font-size: 14px;
}
.wechat-qr-expired {
  margin: 0;
  color: #e6a23c;
  font-size: 13px;
}
:deep(.el-input__wrapper:has(.el-input__inner:placeholder-shown)) .input-action {
  visibility: hidden;
}
.input-action.el-button {
  width: 24px;
  height: 24px;
  padding: 0;
  margin: 0;
  color: #a8abb2;
}
.input-action.el-button:hover {
  color: #409eff;
}
</style>
