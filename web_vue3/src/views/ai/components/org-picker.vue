<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { fetchOrgTree } from '@/api/system/org';
import type { OrgNode } from '@/types';

/**
 * 机构选择器：仅超级管理员需要。超管令牌没有绑定机构，
 * AI 助手的每个请求都必须由这里选定的 orgCode 指定目标机构。
 */
defineProps<{ modelValue: string }>();
const emit = defineEmits<{ (e: 'update:modelValue', value: string): void }>();

const orgTree = ref<OrgNode[]>([]);
const treeProps = { label: 'name', children: 'children', value: 'code' };

onMounted(async () => {
  try {
    orgTree.value = await fetchOrgTree();
  } catch {
    orgTree.value = [];
  }
});
</script>

<template>
  <el-tree-select
    :model-value="modelValue"
    :data="orgTree"
    :props="treeProps"
    node-key="code"
    check-strictly
    default-expand-all
    filterable
    class="org-picker"
    :placeholder="$t('ai.common.pickOrg')"
    @update:model-value="emit('update:modelValue', String($event ?? ''))"
  />
</template>

<style scoped>
.org-picker { width: 260px; }
</style>
