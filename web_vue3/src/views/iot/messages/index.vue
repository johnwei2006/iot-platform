<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { useI18n } from 'vue-i18n';
import { ElMessage } from 'element-plus';
import { listMessages, markRead, unreadCount } from '@/api/system/me';
import type { KbMessage } from '@/types/kb';

const { t } = useI18n();
const loading = ref(false);
const tab = ref('UNREAD');
const messages = ref<KbMessage[]>([]);
const unread = ref(0);

const TYPE_KEYS: Record<string, string> = { ALARM: 'messages.typeAlarm', SYSTEM: 'messages.typeSystem' };

const visibleMessages = computed(() => {
  if (tab.value === 'UNREAD') return messages.value.filter((m) => !m.readAt);
  if (tab.value === 'READ') return messages.value.filter((m) => m.readAt);
  return messages.value;
});

function typeLabel(type?: string) {
  if (!type) return '--';
  const key = TYPE_KEYS[type];
  return key ? t(key) : type;
}

async function refresh() {
  loading.value = true;
  try {
    const [msgRes, unreadRes] = await Promise.all([listMessages(), unreadCount()]);
    messages.value = msgRes.data || [];
    unread.value = unreadRes.data?.count ?? 0;
  } catch (error) {
    ElMessage.error((error as Error).message || t('messages.loadFailed'));
  } finally {
    loading.value = false;
  }
}

async function openMessage(m: KbMessage) {
  if (!m.readAt) {
    try {
      await markRead(m.id);
      await refresh();
    } catch (error) {
      ElMessage.error((error as Error).message || t('messages.markReadFailed'));
    }
  }
}

onMounted(refresh);
</script>

<template>
  <div v-loading="loading">
    <el-card shadow="never">
      <template #header>
        <div class="head-bar">
          <el-segmented v-model="tab" :options="[
            { value: 'UNREAD', label: $t('messages.tabUnread') },
            { value: 'READ', label: $t('messages.tabRead') },
            { value: 'ALL', label: $t('common.all') },
          ]" :props="{ value: 'value', label: 'label' }" />
        </div>
      </template>

      <el-empty v-if="!visibleMessages.length" :description="$t('messages.empty', { tab: $t(tab === 'UNREAD' ? 'messages.tabUnread' : tab === 'READ' ? 'messages.tabRead' : 'common.all') })" />
      <div v-else class="msg-list">
        <button v-for="m in visibleMessages" :key="m.id" class="kb-tile msg-item kb-press"
          :class="{ 'is-ok': !!m.readAt }" @click="openMessage(m)">
          <div class="msg-item__main">
            <span class="msg-item__title">{{ typeLabel(m.type) }} · {{ m.title }}</span>
            <span class="msg-item__sub">{{ m.content || '—' }}</span>
          </div>
          <span class="msg-item__time">{{ (m.createdAt || '').replace('T', ' ').slice(0, 16) }}</span>
        </button>
      </div>
    </el-card>
  </div>
</template>

<style scoped>
.head-bar { display: flex; justify-content: space-between; align-items: center; }
.msg-list { display: flex; flex-direction: column; gap: 10px; }
.msg-item { display: flex; align-items: center; justify-content: space-between; padding: 14px 16px; cursor: pointer; font: inherit; color: inherit; text-align: left; width: 100%; }
.msg-item.is-ok { background: var(--kb-success-bg); border-color: #cfe6d5; }
.msg-item__main { display: flex; flex-direction: column; gap: 4px; }
.msg-item__title { font-weight: 600; }
.msg-item__sub { font-size: var(--kb-fs-caption); color: var(--kb-text-muted); }
.msg-item__time { font-size: var(--kb-fs-caption); color: var(--kb-text-muted); }
</style>
