<script lang="ts" setup>
import type { VxeTableGridOptions } from '#/adapter/vxe-table';
import type { LlmItem } from '#/api/system/llm';

import { Page, VbenButton, useVbenModal } from '@vben/common-ui';

import { ElMessage, ElMessageBox, ElTag } from 'element-plus';

import { useVbenVxeGrid } from '#/adapter/vxe-table';
import {
  activateLlmApi,
  deleteLlmApi,
  getLlmListApi,
  testLlmApi,
} from '#/api/system/llm';
import { $t } from '#/locales';

import LlmForm from './llm-form.vue';

// ------------------------------------------------------------------
// 新增/编辑弹窗（项目封装 useVbenModal，新增/编辑共用）
// ------------------------------------------------------------------

const [LlmFormModal, llmFormApi] = useVbenModal({
  connectedComponent: LlmForm,
});

function openAdd() {
  llmFormApi.setData({}).open();
}

function openEdit(row: LlmItem) {
  llmFormApi.setData({ ...row }).open();
}

function onFormSaved() {
  gridApi.reload();
}

// ------------------------------------------------------------------
// 列表
// ------------------------------------------------------------------

const gridOptions: VxeTableGridOptions<LlmItem> = {
  columns: [
    { type: 'seq', title: '#', width: 50 },
    { field: 'name', title: $t('llm.name'), minWidth: 140, showOverflow: true },
    { field: 'model', title: $t('llm.model'), minWidth: 130, showOverflow: true },
    {
      field: 'baseUrl',
      title: $t('llm.baseUrl'),
      minWidth: 220,
      showOverflow: true,
    },
    { field: 'apiKey', title: $t('llm.apiKey'), minWidth: 140, showOverflow: true },
    {
      field: 'enabled',
      title: $t('llm.status'),
      width: 90,
      slots: { default: 'status' },
    },
    {
      field: 'isActive',
      title: $t('llm.role'),
      width: 90,
      slots: { default: 'role' },
    },
    {
      field: 'createTime',
      title: $t('llm.createTime'),
      width: 165,
      formatter: ({ cellValue }) =>
        typeof cellValue === 'string' ? cellValue.replace('T', ' ') : (cellValue ?? ''),
    },
    { title: $t('llm.action'), width: 220, fixed: 'right', slots: { default: 'action' } },
  ],
  pagerConfig: { enabled: true },
  proxyConfig: {
    ajax: {
      query: async ({ page }, formValues) => {
        return await getLlmListApi({
          name: formValues?.name,
          pageNo: page.currentPage,
          pageSize: page.pageSize,
        });
      },
    },
  },
  toolbarConfig: {
    custom: true,
    refresh: true,
    refreshOptions: { code: 'query' },
    search: true,
  },
};

const [Grid, gridApi] = useVbenVxeGrid({
  gridOptions,
  formOptions: {
    schema: [
      {
        component: 'Input',
        componentProps: { placeholder: $t('llm.nameSearchPlaceholder') },
        fieldName: 'name',
        label: $t('llm.nameSearch'),
      },
    ],
  },
});

// ------------------------------------------------------------------
// 行操作
// ------------------------------------------------------------------

async function testConnect(row: LlmItem) {
  const loading = ElMessage({
    message: $t('llm.testing'),
    type: 'info',
    duration: 0,
  });
  try {
    const result = await testLlmApi(row.id, row.timeoutSeconds);
    loading.close();
    ElMessage.success(
      $t('llm.testSuccess', { model: result.model, ms: result.elapsedMs }),
    );
  } catch (error) {
    loading.close();
    // request 客户端对带响应的错误抛出的是后端 R 报文（普通对象），可读原因在 message 字段
    const reason = (error as { message?: string })?.message ?? String(error);
    ElMessage.error($t('llm.testFailed', { reason }));
  }
}

async function activate(row: LlmItem) {
  await ElMessageBox.confirm(
    $t('llm.activateConfirm', { name: row.name }),
    $t('llm.activateTitle'),
    { type: 'warning' },
  );
  await activateLlmApi(row.id);
  ElMessage.success($t('llm.activateSuccess'));
  gridApi.reload();
}

async function remove(row: LlmItem) {
  if (row.isActive === 1) {
    ElMessage.warning($t('llm.deleteConfirm', { name: row.name }));
    return;
  }
  await ElMessageBox.confirm(
    $t('llm.deleteConfirm', { name: row.name }),
    $t('llm.deleteTitle'),
    { type: 'warning' },
  );
  await deleteLlmApi(row.id);
  ElMessage.success($t('llm.deleteSuccess'));
  gridApi.reload();
}
</script>

<template>
  <Page auto-content-height>
    <LlmFormModal @saved="onFormSaved" />
    <Grid>
      <template #toolbar-actions>
        <VbenButton
          v-access:code="'System:Llm:Add'"
          variant="default"
          @click="openAdd"
        >
          {{ $t('llm.add') }}
        </VbenButton>
      </template>

      <template #status="{ row }">
        <ElTag :type="(row as LlmItem).enabled === 1 ? 'success' : 'info'" size="small">
          {{
            (row as LlmItem).enabled === 1
              ? $t('llm.enabledOn')
              : $t('llm.enabledOff')
          }}
        </ElTag>
      </template>

      <template #role="{ row }">
        <!-- 主/备语义：激活=主配置；其余启用配置=备选链成员；停用不参与 -->
        <ElTag
          v-if="(row as LlmItem).isActive === 1"
          type="warning"
          size="small"
          effect="dark"
        >
          {{ $t('llm.primary') }}
        </ElTag>
        <ElTag
          v-else-if="(row as LlmItem).enabled === 1"
          type="primary"
          size="small"
          effect="plain"
        >
          {{ $t('llm.backup') }}
        </ElTag>
        <ElTag v-else type="info" size="small" effect="plain">
          {{ $t('llm.enabledOff') }}
        </ElTag>
      </template>

      <template #action="{ row }">
        <VbenButton
          v-access:code="'System:Llm:Edit'"
          variant="link"
          size="sm"
          @click="openEdit(row as LlmItem)"
        >
          {{ $t('llm.edit') }}
        </VbenButton>
        <VbenButton
          v-access:code="'System:Llm:Edit'"
          variant="link"
          size="sm"
          @click="testConnect(row as LlmItem)"
        >
          {{ $t('llm.test') }}
        </VbenButton>
        <VbenButton
          v-access:code="'System:Llm:Activate'"
          variant="link"
          size="sm"
          :disabled="(row as LlmItem).isActive === 1"
          @click="activate(row as LlmItem)"
        >
          {{ $t('llm.activate') }}
        </VbenButton>
        <VbenButton
          v-access:code="'System:Llm:Delete'"
          variant="link"
          size="sm"
          class="text-destructive"
          :disabled="(row as LlmItem).isActive === 1"
          @click="remove(row as LlmItem)"
        >
          {{ $t('llm.delete') }}
        </VbenButton>
      </template>
    </Grid>
  </Page>
</template>
