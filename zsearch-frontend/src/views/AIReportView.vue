<template>
  <div class="report-page">
    <section class="panel">
      <div class="toolbar">
        <el-select
          v-model="query.reportType"
          size="small"
          clearable
          placeholder="全部类型"
          class="type-select"
          @change="handleSearch"
        >
          <el-option
            v-for="item in REPORT_TYPES"
            :key="item.value"
            :label="item.label"
            :value="item.value"
          />
        </el-select>
        <el-input
          v-model="query.keywords"
          size="small"
          clearable
          placeholder="报告标题"
          class="search-input"
          @keyup.enter="handleSearch"
        />
        <el-button type="primary" size="small" :icon="Search" @click="handleSearch">查询</el-button>
        <el-button size="small" @click="resetSearch">重置</el-button>
        <span class="spacer"></span>
        <el-button size="small" :icon="Refresh" :loading="loading" @click="load()">刷新</el-button>
      </div>

      <el-table
        v-loading="loading"
        :data="records"
        size="small"
        class="report-table"
        empty-text="暂无AI报告"
      >
        <el-table-column label="报告标题" min-width="260" show-overflow-tooltip>
          <template #default="{ row }">{{ row.title || `未命名报告 #${row.id}` }}</template>
        </el-table-column>
        <el-table-column prop="reportTypeName" label="类型" width="140" show-overflow-tooltip />
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tooltip :disabled="!row.errorMsg" :content="row.errorMsg || ''" placement="top">
              <el-tag size="small" :type="statusTagType(row.status)">
                {{ row.statusName || statusText(row.status) }}
              </el-tag>
            </el-tooltip>
          </template>
        </el-table-column>
        <el-table-column label="创建人" width="110" show-overflow-tooltip>
          <template #default="{ row }">{{ row.createUserName || '-' }}</template>
        </el-table-column>
        <el-table-column label="创建时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.createTime) }}</template>
        </el-table-column>
        <el-table-column label="更新时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.updateTime) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="170" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" :disabled="row.status !== 2" @click="openPreview(row)">
              预览
            </el-button>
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
            <el-button link type="danger" size="small" @click="handleDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pager">
        <el-pagination
          background
          layout="total, sizes, prev, pager, next"
          :current-page="query.pageNo"
          :page-size="query.pageSize"
          :page-sizes="[10, 20, 50]"
          :total="total"
          @current-change="handlePageChange"
          @size-change="handleSizeChange"
        />
      </div>
    </section>

    <el-dialog v-model="previewVisible" :title="previewTitle" width="760px" top="6vh">
      <pre class="report-text">{{ previewText }}</pre>
      <template #footer>
        <el-button @click="previewVisible = false">关闭</el-button>
        <el-button
          type="primary"
          :icon="Download"
          :loading="downloadLoading"
          @click="downloadPreview"
        >
          下载报告
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onActivated, onBeforeUnmount, onDeactivated, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Download, Refresh, Search } from '@element-plus/icons-vue'
import {
  deleteAIReport,
  downloadAIReport,
  fetchAIReportDetail,
  fetchAIReports
} from '../api'
import { downloadBlob, formatDateTime } from '../utils/format'

const REPORT_TYPES = [
  { value: 1, label: '简报' },
  { value: 2, label: '快报-通用查询' },
  { value: 3, label: '快报-关键词监测' },
  { value: 4, label: '快报-信源监测' }
]

const STATUS_META = {
  0: { text: '待提交', type: 'info' },
  1: { text: '生成中', type: 'warning' },
  2: { text: '成功', type: 'success' },
  3: { text: '失败', type: 'danger' }
}

const query = reactive({
  pageNo: 1,
  pageSize: 10,
  reportType: null,
  keywords: ''
})

const records = ref([])
const total = ref(0)
const loading = ref(false)
const downloadingId = ref(null)

const previewVisible = ref(false)
const previewTitle = ref('')
const previewText = ref('')
const previewId = ref(null)
const downloadLoading = ref(false)

function statusText(status) {
  return STATUS_META[status]?.text || '未知'
}

function statusTagType(status) {
  return STATUS_META[status]?.type || 'info'
}

function reportMarkdown(documentText) {
  if (!documentText) return ''
  try {
    const document = JSON.parse(documentText)
    if (document.plain_text || document.plainText) return document.plain_text || document.plainText
    if (Array.isArray(document.sections) && document.sections.length) {
      return document.sections
        .map((section) => {
          const heading = section.heading ? `## ${section.heading}\n\n` : ''
          return `${heading}${section.markdown || ''}`
        })
        .join('\n\n')
    }
    return document.html || ''
  } catch {
    return documentText
  }
}

function safeFileName(name) {
  return (name || 'AI报告').replace(/[\\/:*?"<>|]/g, '_')
}

async function load(silent = false) {
  if (!silent) loading.value = true
  try {
    const data = await fetchAIReports({
      pageNo: query.pageNo,
      pageSize: query.pageSize,
      reportType: query.reportType || null,
      keywords: query.keywords.trim() || null
    })
    records.value = data?.records || []
    total.value = data?.total || 0
    if (hasActive()) startPolling()
  } catch (error) {
    if (!silent) ElMessage.error(error.message || '报告加载失败')
  } finally {
    if (!silent) loading.value = false
  }
}

function handleSearch() {
  query.pageNo = 1
  load()
}

function resetSearch() {
  query.reportType = null
  query.keywords = ''
  handleSearch()
}

function handlePageChange(value) {
  query.pageNo = value
  load()
}

function handleSizeChange(value) {
  query.pageSize = value
  query.pageNo = 1
  load()
}

async function openPreview(row) {
  try {
    const detail = await fetchAIReportDetail(row.id)
    previewTitle.value = detail.title || `AI报告 #${row.id}`
    previewText.value = reportMarkdown(detail.document) || '报告内容为空'
    previewId.value = detail.id
    previewVisible.value = true
  } catch (error) {
    ElMessage.error(error.message || '报告详情加载失败')
  }
}

async function downloadById(id, name) {
  const blob = await downloadAIReport(id)
  downloadBlob(blob, `${safeFileName(name)}.md`)
}

async function handleDownload(row) {
  downloadingId.value = row.id
  try {
    await downloadById(row.id, row.title || `AI报告-${row.id}`)
  } catch (error) {
    ElMessage.error(error.message || '下载失败')
  } finally {
    downloadingId.value = null
  }
}

async function downloadPreview() {
  if (!previewId.value) return
  downloadLoading.value = true
  try {
    await downloadById(previewId.value, previewTitle.value)
  } catch (error) {
    ElMessage.error(error.message || '下载失败')
  } finally {
    downloadLoading.value = false
  }
}

async function handleDelete(row) {
  try {
    await ElMessageBox.confirm(`确定删除报告「${row.title || `#${row.id}`}」？`, '删除确认', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await deleteAIReport(row.id)
    ElMessage.success('已删除')
    if (records.value.length === 1 && query.pageNo > 1) {
      query.pageNo -= 1
    }
    await load()
  } catch (error) {
    ElMessage.error(error.message || '删除失败')
  }
}

let pollTimer = null

function hasActive() {
  return records.value.some((row) => row.status === 0 || row.status === 1)
}

function startPolling() {
  if (pollTimer) return
  pollTimer = setInterval(async () => {
    await load(true)
    if (!hasActive()) stopPolling()
  }, 3000)
}

function stopPolling() {
  if (pollTimer) {
    clearInterval(pollTimer)
    pollTimer = null
  }
}

onActivated(() => load())

onDeactivated(() => stopPolling())

onBeforeUnmount(() => stopPolling())
</script>

<style scoped>
.report-page {
  display: flex;
  flex-direction: column;
  height: 100%;
  padding: 18px 24px 22px;
  overflow-y: auto;
  box-sizing: border-box;
}

.panel {
  display: flex;
  flex: 1;
  flex-direction: column;
  min-height: 360px;
  padding: 14px 20px 16px;
  background: #fff;
  border: 1px solid var(--border);
  border-radius: 14px;
}

.toolbar {
  display: flex;
  align-items: center;
  gap: 8px;
  padding-bottom: 12px;
}

.spacer {
  flex: 1;
}

.type-select {
  width: 160px;
}

.search-input {
  width: 220px;
}

.report-table {
  flex: 1;
  min-height: 280px;
}

.pager {
  display: flex;
  justify-content: flex-end;
  padding-top: 12px;
}

.report-text {
  max-height: 62vh;
  margin: 0;
  padding: 16px 18px;
  overflow: auto;
  font-family: inherit;
  font-size: 13px;
  line-height: 1.8;
  color: #2c3a4d;
  white-space: pre-wrap;
  word-break: break-word;
  background: #fafbfd;
  border: 1px solid #eef2f8;
  border-radius: 10px;
}
</style>
