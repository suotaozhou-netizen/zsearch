<template>
  <div class="export-page">
    <section class="panel">
      <div class="panel-head">
        <div class="panel-title">新建导出</div>
        <div class="panel-actions">
          <el-button size="small" :loading="realtimeLoading" @click="handleRealtime">
            实时导出（前1000条）
          </el-button>
          <el-button type="primary" size="small" :loading="creating" @click="handleCreateTask">
            创建离线任务
          </el-button>
        </div>
      </div>

      <div class="form-row">
        <div class="form-item">
          <span class="label">任务名称</span>
          <el-input
            v-model="form.taskName"
            size="small"
            maxlength="100"
            show-word-limit
            clearable
            placeholder="如：11月品牌舆情全量导出"
            class="task-name-input"
            @keyup.enter="handleCreateTask"
          />
        </div>
        <div class="form-item">
          <span class="label">任务来源</span>
          <SegmentedControl
            :options="MONITOR_TYPES"
            :model-value="monitorType"
            size="small"
            @update:model-value="(value) => (monitorType = value)"
          />
        </div>
        <div v-if="monitorType !== 0" class="form-item">
          <span class="label">监测方案</span>
          <el-select
            v-model="form.settingId"
            size="small"
            clearable
            filterable
            placeholder="选择监测方案"
            class="setting-select"
          >
            <el-option-group
              v-for="group in settingGroups"
              :key="group.name"
              :label="group.name"
            >
              <el-option
                v-for="setting in group.settings"
                :key="setting.id"
                :label="setting.name"
                :value="setting.id"
              />
            </el-option-group>
          </el-select>
        </div>
        <span class="hint">导出该来源全部数据，单任务上限 10 万条</span>
      </div>
    </section>

    <section class="panel task-panel">
      <div class="panel-head">
        <div class="panel-title">导出任务</div>
        <div class="panel-actions">
          <span class="hint">仅显示最近 50 条</span>
          <el-button size="small" :icon="Refresh" :loading="listLoading" @click="loadTasks()">
            刷新
          </el-button>
        </div>
      </div>

      <div class="task-search">
        <el-input
          v-model="filterForm.taskName"
          size="small"
          clearable
          placeholder="任务名称"
          class="search-input"
          @keyup.enter="handleTaskSearch"
        />
        <el-select
          v-model="filterForm.monitorType"
          size="small"
          clearable
          placeholder="任务来源"
          class="search-select"
        >
          <el-option
            v-for="item in MONITOR_TYPES"
            :key="item.value"
            :label="item.label"
            :value="item.value"
          />
        </el-select>
        <el-button type="primary" size="small" :icon="Search" @click="handleTaskSearch">
          查询
        </el-button>
        <el-button size="small" @click="resetTaskSearch">重置</el-button>
      </div>

      <el-table
        v-loading="listLoading"
        :data="tasks"
        size="small"
        class="task-table"
        empty-text="暂无导出任务"
      >
        <el-table-column prop="taskName" label="任务名称" min-width="220" show-overflow-tooltip />
        <el-table-column label="任务来源" width="110">
          <template #default="{ row }">{{ monitorTypeText(row.monitorType) }}</template>
        </el-table-column>
        <el-table-column label="导出人" width="110" show-overflow-tooltip>
          <template #default="{ row }">{{ row.createUserName || '-' }}</template>
        </el-table-column>
        <el-table-column label="数据量" width="130">
          <template #default="{ row }">
            {{ row.exportedRows ?? 0 }} / {{ row.totalRows ?? 0 }}
          </template>
        </el-table-column>
        <el-table-column label="状态" width="110">
          <template #default="{ row }">
            <el-tooltip
              :disabled="!row.errorMsg"
              :content="row.errorMsg || ''"
              placement="top"
            >
              <el-tag size="small" :type="statusTagType(row.status)">
                {{ row.statusText || statusText(row.status) }}
              </el-tag>
            </el-tooltip>
          </template>
        </el-table-column>
        <el-table-column label="创建时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.createTime) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="90" fixed="right">
          <template #default="{ row }">
            <el-button
              link
              type="primary"
              size="small"
              :disabled="row.status !== 2"
              :loading="downloadingId === row.id"
              @click="handleDownload(row)"
            >
              下载
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </section>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { Refresh, Search } from '@element-plus/icons-vue'
import SegmentedControl from '../components/SegmentedControl.vue'
import {
  createExportTask,
  downloadExportTask,
  exportRealtime,
  fetchExportTasks,
  fetchMonitorTree,
  fetchSourceMonitorTree
} from '../api'
import { downloadBlob, formatDateTime } from '../utils/format'

const MONITOR_TYPES = [
  { value: 0, label: '通用检索' },
  { value: 1, label: '关键词监测' },
  { value: 2, label: '定向监测' }
]

const DEFAULT_FIELDS = ['title', 'name', 'source', 'url', 'createdAt', 'emotion', 'contentType', 'informationType', 'address']

const STATUS_META = {
  0: { text: '待处理', type: 'info' },
  1: { text: '处理中', type: 'warning' },
  2: { text: '成功', type: 'success' },
  3: { text: '失败', type: 'danger' }
}

const monitorType = ref(0)
const keywordGroups = ref([])
const sourceGroups = ref([])

const form = reactive({
  taskName: '',
  settingId: null
})

const filterForm = reactive({
  taskName: '',
  monitorType: null
})

const appliedFilter = reactive({
  taskName: '',
  monitorType: null
})

const tasks = ref([])
const listLoading = ref(false)
const creating = ref(false)
const realtimeLoading = ref(false)
const downloadingId = ref(null)

const settingGroups = computed(() => {
  const groups = monitorType.value === 1 ? keywordGroups.value
    : monitorType.value === 2 ? sourceGroups.value
      : []
  return groups
    .map((group) => ({
      name: group.name,
      settings: (group.settings || []).map((item) => ({ id: item.id, name: item.name }))
    }))
    .filter((group) => group.settings.length)
})

function monitorTypeText(code) {
  return MONITOR_TYPES.find((item) => item.value === code)?.label || '-'
}

function statusText(status) {
  return STATUS_META[status]?.text || '未知'
}

function statusTagType(status) {
  return STATUS_META[status]?.type || 'info'
}

function validate(needName) {
  if (needName && !form.taskName.trim()) {
    ElMessage.warning('请输入任务名称')
    return false
  }
  if (monitorType.value !== 0 && !form.settingId) {
    ElMessage.warning('请选择监测方案')
    return false
  }
  return true
}

function buildPayload() {
  const payload = {
    monitorType: monitorType.value,
    searchScope: 'FULL_TEXT',
    sortBy: 'createdAt',
    sortOrder: 'desc',
    fields: [...DEFAULT_FIELDS]
  }
  if (monitorType.value !== 0) {
    payload.settingId = form.settingId
  }
  const name = form.taskName.trim()
  if (name) payload.taskName = name
  return payload
}

function exportFileName(fallback) {
  const name = form.taskName.trim()
  return name ? `${name}.xlsx` : fallback
}

async function handleRealtime() {
  if (!validate(false)) return
  realtimeLoading.value = true
  try {
    const blob = await exportRealtime({ ...buildPayload(), scope: 'first_1000' })
    downloadBlob(blob, exportFileName(`文章导出_${formatDateTime(new Date()).replace(/[: -]/g, '')}.xlsx`))
    ElMessage.success('实时导出已开始下载')
  } catch (error) {
    ElMessage.error(error.message || '实时导出失败')
  } finally {
    realtimeLoading.value = false
  }
}

async function handleCreateTask() {
  if (!validate(true)) return
  creating.value = true
  try {
    const task = await createExportTask({ ...buildPayload(), scope: 'all' })
    ElMessage.success(`离线任务已创建，共 ${task?.totalRows ?? 0} 条待导出`)
    await loadTasks()
    startPolling()
  } catch (error) {
    ElMessage.error(error.message || '创建离线任务失败')
  } finally {
    creating.value = false
  }
}

async function handleDownload(row) {
  downloadingId.value = row.id
  try {
    const blob = await downloadExportTask(row.id)
    downloadBlob(blob, `${row.taskName || '文章导出'}.xlsx`)
  } catch (error) {
    ElMessage.error(error.message || '下载失败')
  } finally {
    downloadingId.value = null
  }
}

async function loadTasks(silent = false) {
  if (!silent) listLoading.value = true
  try {
    const payload = { pageNo: 1, pageSize: 50 }
    if (appliedFilter.taskName) payload.keywords = appliedFilter.taskName
    if (appliedFilter.monitorType !== null && appliedFilter.monitorType !== undefined) {
      payload.monitorType = appliedFilter.monitorType
    }
    const page = await fetchExportTasks(payload)
    tasks.value = page?.records || []
  } catch (error) {
    if (!silent) ElMessage.error(error.message || '任务加载失败')
  } finally {
    if (!silent) listLoading.value = false
  }
}

function handleTaskSearch() {
  appliedFilter.taskName = filterForm.taskName.trim()
  appliedFilter.monitorType = filterForm.monitorType ?? null
  loadTasks()
}

function resetTaskSearch() {
  filterForm.taskName = ''
  filterForm.monitorType = null
  handleTaskSearch()
}

let pollTimer = null

function hasActiveTask() {
  return tasks.value.some((task) => task.status === 0 || task.status === 1)
}

function startPolling() {
  if (pollTimer) return
  pollTimer = setInterval(async () => {
    await loadTasks(true)
    if (!hasActiveTask()) stopPolling()
  }, 3000)
}

function stopPolling() {
  if (pollTimer) {
    clearInterval(pollTimer)
    pollTimer = null
  }
}

async function loadTypeGroups(type) {
  try {
    if (type === 1 && !keywordGroups.value.length) {
      keywordGroups.value = (await fetchMonitorTree()) || []
    }
    if (type === 2 && !sourceGroups.value.length) {
      sourceGroups.value = (await fetchSourceMonitorTree()) || []
    }
  } catch (error) {
    ElMessage.error(error.message || '监测方案加载失败')
  }
}

watch(monitorType, (value) => {
  form.settingId = null
  loadTypeGroups(value)
})

onMounted(async () => {
  await loadTasks()
  if (hasActiveTask()) startPolling()
})

onBeforeUnmount(() => {
  stopPolling()
})
</script>

<style scoped>
.export-page {
  display: flex;
  flex-direction: column;
  gap: 14px;
  height: 100%;
  padding: 18px 24px 22px;
  overflow-y: auto;
  box-sizing: border-box;
}

.panel {
  padding: 14px 20px 16px;
  background: #fff;
  border: 1px solid var(--border);
  border-radius: 14px;
}

.task-panel {
  display: flex;
  flex: 1;
  flex-direction: column;
  min-height: 320px;
}

.panel-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.panel-title {
  font-size: 14px;
  font-weight: 600;
  color: #1d2b42;
}

.panel-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.hint {
  font-size: 11px;
  color: var(--text-muted);
}

.form-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px 20px;
  padding-top: 4px;
}

.form-item {
  display: flex;
  align-items: center;
  gap: 8px;
}

.label {
  flex-shrink: 0;
  font-size: 12px;
  color: var(--text-muted);
}

.task-name-input {
  width: 260px;
}

.setting-select {
  width: 200px;
}

.task-search {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 0 12px;
  border-top: 1px dashed #e8eef7;
}

.search-input {
  width: 220px;
}

.search-select {
  width: 140px;
}

.task-table {
  flex: 1;
  min-height: 260px;
}
</style>