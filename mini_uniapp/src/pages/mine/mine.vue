<script setup lang="ts">
import { ref } from 'vue';
import { onShow } from '@dcloudio/uni-app';
import { useUserStore } from '@/store/modules/user';
import { storage } from '@/utils/storage';

const userStore = useUserStore();
const large = ref(storage.get<boolean>('largeFont') || false);

function onLargeChange(e: any) {
  large.value = !!e?.detail?.value;
  storage.set('largeFont', large.value);
  uni.showToast({ title: large.value ? '已开启大字号' : '已恢复标准字号', icon: 'none' });
}

function goControlLogs() {
  uni.navigateTo({ url: '/pages/control-logs/control-logs' });
}

function goAlarms() {
  uni.navigateTo({ url: '/pages/alarms/alarms' });
}

function logout() {
  uni.showModal({
    title: '退出登录',
    content: '确定要退出当前账号吗？',
    success: (res) => {
      if (!res.confirm) return;
      userStore.logout();
      uni.reLaunch({ url: '/pages/login/login' });
    },
  });
}

onShow(() => {
  large.value = storage.get<boolean>('largeFont') || false;
});
</script>
<template>
  <scroll-view scroll-y class="page" :class="{ 'kb-large': large }">
    <view class="kb-card user-card">
      <view class="avatar">{{ (userStore.userInfo?.nickname || '未')[0] }}</view>
      <view class="user-main">
        <text class="user-name">{{ userStore.userInfo?.nickname || '未登录' }}</text>
        <text class="user-sub">{{ userStore.userInfo?.username || '-' }}</text>
      </view>
    </view>

    <view class="section-title">常用</view>
    <view class="kb-card link-row kb-press" @tap="goControlLogs">
      <text>控制记录</text><text class="chev">›</text>
    </view>
    <view class="kb-card link-row kb-press" @tap="goAlarms">
      <text>告警中心</text><text class="chev">›</text>
    </view>

    <view class="section-title">显示</view>
    <view class="kb-card link-row">
      <view class="link-main">
        <text>大字号模式</text>
        <text class="link-sub">适老显示，全局放大文字</text>
      </view>
      <switch :checked="large" color="#17573F" @change="onLargeChange" />
    </view>

    <view class="btn danger" hover-class="kb-press" @tap="logout">退出登录</view>
  </scroll-view>
</template>
<style scoped lang="scss">
.page { padding: 24rpx; min-height: 100vh; box-sizing: border-box; }
.user-card { display: flex; align-items: center; gap: 22rpx; padding: 28rpx 30rpx; }
.avatar { width: 96rpx; height: 96rpx; border-radius: 50%; background: $kb-brand; color: #fff; font-size: 40rpx; display: flex; align-items: center; justify-content: center; }
.user-main { display: flex; flex-direction: column; gap: 6rpx; }
.user-name { font-size: 32rpx; font-weight: 700; color: $kb-text; }
.user-sub { font-size: 24rpx; color: $kb-text-muted; }
.section-title { font-size: 30rpx; font-weight: 700; color: $kb-text; margin: 30rpx 6rpx 16rpx; }
.link-row { display: flex; align-items: center; justify-content: space-between; padding: 26rpx 30rpx; margin-bottom: 14rpx; font-size: 28rpx; color: $kb-text; }
.link-main { display: flex; flex-direction: column; gap: 6rpx; }
.link-sub { font-size: 23rpx; color: $kb-text-muted; }
.chev { color: $kb-brand; font-size: 36rpx; }
.btn { text-align: center; padding: 22rpx 0; border-radius: $kb-radius-btn; font-size: 28rpx; font-weight: 600; }
.btn.danger { background: #fff; color: $kb-danger; border: 1rpx solid #efd0cf; margin-top: 30rpx; }
.kb-large .link-row { font-size: 31rpx; }
</style>
