<script setup lang="ts">
import { reactive, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { useI18n } from 'vue-i18n';
import { ElMessage, type FormInstance, type FormRules } from 'element-plus';
import { User, Lock, View, Hide, CircleClose } from '@element-plus/icons-vue';
import { useUserStore } from '@/stores/modules/user';
import { qrConnectUrl } from '@/api/system/auth';
import type { LoginPayload } from '@/types';

const { t } = useI18n();
const router = useRouter();
const route = useRoute();
const userStore = useUserStore();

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
      const redirect = (route.query.redirect as string) || '/home';
      router.push(redirect);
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

/** 微信扫码登录：取授权页 URL（服务端下发 state），保存 state 与深层链接后整页跳转。 */
const wechatLoading = ref(false);
const handleWechatLogin = async () => {
  errorMessage.value = '';
  wechatLoading.value = true;
  try {
    const cfg = await qrConnectUrl();
    sessionStorage.setItem('wechat_qr_state', cfg.state);
    const redirect = (route.query.redirect as string) || '/home';
    sessionStorage.setItem('wechat_qr_redirect', redirect);
    window.location.href = cfg.url;
  } catch (error) {
    ElMessage.error((error as Error).message || t('login.loginFailed'));
  } finally {
    wechatLoading.value = false;
  }
};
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
