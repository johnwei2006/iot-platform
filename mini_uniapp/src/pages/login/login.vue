<script setup lang="ts">
import { reactive, ref } from 'vue';
import { onLoad } from '@dcloudio/uni-app';
import { useUserStore } from '@/store/modules/user';
import { scanGatewayBind } from '@/api/user';
import type { LoginPayload } from '@/types';

const userStore = useUserStore();
const loading = ref(false);
const wechatLoading = ref(false);
const form = reactive<LoginPayload>({ username: '', password: '' });

/** 扫码进入时携带的网关编码（小程序码 scene=g=<gatewayCode>） */
const gatewayCode = ref('');
const scanProcessing = ref(false);

onLoad((options) => {
  const scene = options && options.scene ? decodeURIComponent(options.scene) : '';
  for (const pair of scene.split('&')) {
    const idx = pair.indexOf('=');
    if (idx > 0 && pair.slice(0, idx) === 'g') {
      gatewayCode.value = pair.slice(idx + 1);
    }
  }
  if (gatewayCode.value) {
    void handleGatewayScan();
  }
});

/** uni.login Promise 化（code 微信一次性，每次调用需重新获取）。 */
const getLoginCode = () =>
  new Promise<string>((resolve, reject) => {
    uni.login({
      provider: 'weixin',
      success: (res) => resolve(res.code),
      fail: (err) => reject(err),
    });
  });

/**
 * 网关二维码扫码进入：先调绑定编排（已绑定校验/绑定/自动开通），随后微信登录进入首页。
 * BOUND_OTHER（已被他人绑定）仅提示，不自动进入。
 */
const handleGatewayScan = async () => {
  scanProcessing.value = true;
  try {
    const code = await getLoginCode();
    const res = await scanGatewayBind(code, gatewayCode.value);
    const result = res.data && res.data.result;
    if (result === 'BOUND_OTHER') {
      uni.showModal({ title: '提示', content: '此网关已经被其他人绑定', showCancel: false });
      return;
    }
    if (result === 'BOUND_SELF') {
      uni.showToast({ title: '网关已绑定', icon: 'none' });
    } else {
      uni.showToast({
        title: res.data && res.data.provisioned ? '开通并绑定成功' : '绑定成功',
        icon: 'success',
      });
    }
    await userStore.wechatLogin();
    uni.switchTab({ url: '/pages/index/index' });
  } catch {
    // uni.login 失败或后端校验失败均由拦截统一提示
  } finally {
    scanProcessing.value = false;
  }
};

/** 账号密码登录（备用入口）。 */
const handleLogin = async () => {
  if (!form.username || !form.password) {
    uni.showToast({ title: '请输入用户名和密码', icon: 'none' });
    return;
  }
  loading.value = true;
  try {
    await userStore.login(form);
    uni.showToast({ title: '登录成功', icon: 'success' });
    uni.switchTab({ url: '/pages/index/index' });
  } catch {
    // 错误已在 request 拦截中统一提示
  } finally {
    loading.value = false;
  }
};

/** 微信一键登录：uni.login 拿 code，由后端调 jscode2session 换令牌。 */
const handleWechatLogin = async () => {
  wechatLoading.value = true;
  try {
    await userStore.wechatLogin();
    uni.showToast({ title: '登录成功', icon: 'success' });
    uni.switchTab({ url: '/pages/index/index' });
  } catch {
    // uni.login 失败或后端校验失败均由拦截统一提示
  } finally {
    wechatLoading.value = false;
  }
};
</script>

<template>
  <view class="login">
    <view v-if="scanProcessing" class="scan-tip">正在处理网关绑定，请稍候...</view>
    <view class="btn btn-primary" hover-class="btn-hover" @tap="handleWechatLogin">
      {{ wechatLoading ? '微信登录中...' : '微信一键登录' }}
    </view>

    <view class="divider"><text class="divider-text">或使用账号密码登录</text></view>

    <view class="field">
      <text class="label">用户名</text>
      <input class="input" v-model="form.username" placeholder="请输入用户名" />
    </view>
    <view class="field">
      <text class="label">密码</text>
      <input class="input" v-model="form.password" password placeholder="请输入密码" />
    </view>
    <view class="btn" hover-class="btn-hover" @tap="handleLogin">
      {{ loading ? '登录中...' : '登录' }}
    </view>
  </view>
</template>

<style scoped>
.login {
  padding: 60rpx;
  display: flex;
  flex-direction: column;
  gap: 40rpx;
}
.field {
  display: flex;
  flex-direction: column;
  gap: 12rpx;
}
.label {
  font-size: 28rpx;
  color: #666;
}
.input {
  height: 80rpx;
  border: 1rpx solid #ddd;
  border-radius: 8rpx;
  padding: 0 20rpx;
  font-size: 28rpx;
  background: #fff;
}
.btn {
  height: 80rpx;
  line-height: 80rpx;
  text-align: center;
  border-radius: 8rpx;
  font-size: 28rpx;
  background: #fff;
  border: 1rpx solid #ddd;
}
.btn-primary {
  background: #07c160;
  color: #fff;
  border: none;
  margin-top: 40rpx;
}
.btn-hover {
  opacity: 0.8;
}
.scan-tip {
  font-size: 28rpx;
  color: #07c160;
  text-align: center;
}
.divider {
  display: flex;
  align-items: center;
  gap: 20rpx;
}
.divider-text {
  font-size: 24rpx;
  color: #999;
}
</style>
