<template>
  <div class="article-feed">
    <div v-if="loading" class="feed-skeleton">
      <div v-for="index in 3" :key="index" class="skeleton-card">
        <div class="skeleton-line w-30"></div>
        <div class="skeleton-line w-70 tall"></div>
        <div class="skeleton-line w-90"></div>
        <div class="skeleton-line w-60"></div>
      </div>
    </div>

    <template v-else>
      <div v-if="selectable && articles.length" class="feed-toolbar">
        <el-checkbox
          :model-value="allSelected"
          :indeterminate="partiallySelected"
          @change="toggleAll"
        >
          全选本页
        </el-checkbox>
        <span class="sel-count">已选 {{ selectedRows.length }} 条</span>
        <span class="sel-spacer"></span>
        <el-button
          type="primary"
          size="small"
          :disabled="!selectedRows.length"
          @click="openExport"
        >
          导出选中
        </el-button>
      </div>

      <article
        v-for="(row, index) in articles"
        :key="row.id || `${row.url}-${index}`"
        class="article-card"
      >
        <el-checkbox
          v-if="selectable"
          class="row-check"
          :model-value="isSelected(row)"
          @change="() => toggleRow(row)"
        />
        <div class="article-main">
          <div class="article-head">
            <span class="article-index">{{ rowNumber(index) }}.</span>
            <div class="head-author">
              <span class="head-avatar">
                <img
                  v-if="row.avatar && !avatarFailures.has(avatarKey(row))"
                  :src="row.avatar"
                  referrerpolicy="no-referrer"
                  alt=""
                  @error="handleAvatarError(row)"
                />
                <template v-else>{{ (row.name || '未').slice(0, 1) }}</template>
              </span>
              <span class="head-name" :title="row.name || '未知账号'">{{ row.name || '未知账号' }}：</span>
            </div>
            <el-link
              v-if="row.url"
              :href="row.url"
              target="_blank"
              :underline="false"
              class="article-title"
            >
              <template v-for="(segment, segIndex) in titleSegments(row)" :key="segIndex">
                <mark v-if="segment.mark" class="kw-mark">{{ segment.text }}</mark>
                <template v-else>{{ segment.text }}</template>
              </template>
            </el-link>
            <h3 v-else class="article-title">
              <template v-for="(segment, segIndex) in titleSegments(row)" :key="segIndex">
                <mark v-if="segment.mark" class="kw-mark">{{ segment.text }}</mark>
                <template v-else>{{ segment.text }}</template>
              </template>
            </h3>
            <el-tag
              v-if="row.emotion"
              :type="emotionMeta(row.emotion).type"
              effect="light"
              round
              size="small"
              class="emotion-tag"
            >
              {{ row.emotion }}
            </el-tag>
            <el-tag
              v-if="row.contentType"
              :type="contentTypeMeta(row.contentType).type"
              effect="plain"
              size="small"
              class="type-tag"
            >
              {{ contentTypeMeta(row.contentType).label }}
            </el-tag>
            <el-tag
              v-if="row.informationType"
              type="info"
              effect="plain"
              size="small"
              class="type-tag"
            >
              {{ informationTypeMeta(row.informationType).label }}
            </el-tag>
            <span v-if="row.address?.length" class="address-tag" :title="row.address.join('、')">
              {{ row.address.join('、') }}
            </span>
          </div>

          <div class="article-content">
            <div
              v-if="firstVideo(row)"
              class="article-thumb article-video"
              title="播放视频"
              @click="openVideoPreview(row)"
            >
              <video
                v-if="!videoFailures.has(videoKey(row))"
                :src="mediaProxyUrl(firstVideo(row))"
                :poster="firstImage(row)"
                muted
                playsinline
                preload="metadata"
                referrerpolicy="no-referrer"
                @error="handleVideoError(row)"
              ></video>
              <img
                v-else-if="firstImage(row)"
                :src="firstImage(row)"
                referrerpolicy="no-referrer"
                alt=""
                @error="handleImageError"
              />
              <el-icon v-else class="thumb-placeholder"><Picture /></el-icon>
              <span class="video-badge">
                <el-icon><VideoPlay /></el-icon>
              </span>
            </div>
            <div
              v-else-if="firstImage(row)"
              class="article-thumb"
              title="查看大图"
              @click="openImagePreview(row)"
            >
              <img :src="firstImage(row)" referrerpolicy="no-referrer" alt="" @error="handleImageError" />
              <el-icon class="thumb-placeholder"><Picture /></el-icon>
            </div>
            <p v-if="articleText(row)" class="article-text">
              <template v-for="(segment, segIndex) in segmentsFor(row)" :key="segIndex">
                <mark v-if="segment.mark" class="kw-mark">{{ segment.text }}</mark>
                <template v-else>{{ segment.text }}</template>
              </template>
            </p>
          </div>

          <div v-if="keywordStats(row).length" class="kw-row">
            <span v-for="item in keywordStats(row)" :key="item.term" class="kw-chip">
              {{ item.term }}<b>({{ item.count }})</b>
            </span>
          </div>

          <div class="article-footer">
            <div class="metrics">
              <span class="metric"><el-icon><Share /></el-icon>转发 {{ formatCompactCount(row.repostCount) }}</span>
              <span class="metric"><el-icon><ChatDotRound /></el-icon>评论 {{ formatCompactCount(row.commentCount) }}</span>
              <span class="metric"><el-icon><Star /></el-icon>点赞 {{ formatCompactCount(row.likeCount) }}</span>
              <span class="metric"><el-icon><Collection /></el-icon>收藏 {{ formatCompactCount(row.collectCount) }}</span>
              <span class="metric accent"><el-icon><TrendCharts /></el-icon>互动 {{ formatCompactCount(row.interactionCount) }}</span>
            </div>
            <div class="article-actions">
              <el-tooltip content="AI简报" placement="top" :show-after="200">
                <button
                  type="button"
                  class="action-icon action-ai"
                  :class="{ running: aiRunning.has(keyOf(row)) }"
                  :disabled="aiRunning.has(keyOf(row)) || !row.id"
                  aria-label="AI简报"
                  @click="generateAIReport(row)"
                >
                  AI
                </button>
              </el-tooltip>
              <el-tooltip v-if="row.url" content="查看原文" placement="top" :show-after="200">
                <button
                  type="button"
                  class="action-icon action-article"
                  aria-label="查看原文"
                  @click="openArticle(row)"
                >
                  原
                </button>
              </el-tooltip>
              <el-tooltip content="复制链接" placement="top" :show-after="200">
                <button
                  type="button"
                  class="action-icon action-copy"
                  aria-label="复制链接"
                  @click="copyLink(row)"
                >
                  <el-icon><CopyDocument /></el-icon>
                </button>
              </el-tooltip>
            </div>
          </div>
        </div>

        <aside class="article-side">
          <div class="side-platform" :style="{ color: siteInfo(row).color }">
            <img
              v-if="siteInfo(row).logo"
              class="side-logo"
              :src="siteInfo(row).logo"
              alt=""
            />
            <span>{{ siteInfo(row).label }}</span>
          </div>
          <div class="side-time" :title="timeFor(row).label">{{ timeFor(row).value }}</div>
          <div v-if="row.settingName" class="side-setting one-line" :title="row.settingName">
            {{ row.settingName }}
          </div>
        </aside>
      </article>

      <el-empty v-if="!articles.length" :description="emptyText">
        <template v-if="emptyTip" #default>
          <p class="empty-tip">{{ emptyTip }}</p>
        </template>
      </el-empty>
    </template>

    <div v-if="!loading && total > 0" class="pagination-bar">
      <el-pagination
        background
        :current-page="page"
        :page-size="pageSize"
        :page-sizes="pageSizes"
        :total="total"
        layout="total, sizes, prev, pager, next, jumper"
        @current-change="(value) => emit('update:page', value)"
        @size-change="(value) => emit('update:pageSize', value)"
      />
    </div>

    <Teleport to="body">
      <div v-if="exportVisible" class="export-mask" @click.self="closeExport">
        <div class="export-modal" role="dialog" aria-modal="true" aria-label="导出选中信息">
          <div class="export-modal-head">
            <span class="export-modal-title">导出选中信息</span>
            <button type="button" class="export-modal-close" aria-label="关闭" @click="closeExport">✕</button>
          </div>
          <div class="export-modal-body">
            <div class="export-tip">将导出已选 {{ selectedRows.length }} 条信息（Excel 格式），可勾选导出字段：</div>
            <el-checkbox-group v-model="exportFields" class="field-grid">
              <el-checkbox
                v-for="field in EXPORT_FIELDS"
                :key="field.key"
                :value="field.key"
                :label="field.label"
              >
                {{ field.label }}
              </el-checkbox>
            </el-checkbox-group>
          </div>
          <div class="export-modal-foot">
            <el-button @click="closeExport">取消</el-button>
            <el-button
              type="primary"
              :loading="exporting"
              :disabled="!exportFields.length"
              @click="submitExport"
            >
              导出 Excel
            </el-button>
          </div>
        </div>
      </div>
    </Teleport>

    <el-image-viewer
      v-if="viewerVisible"
      :url-list="viewerImages"
      :initial-index="viewerIndex"
      teleported
      hide-on-click-modal
      @close="viewerVisible = false"
    />

    <Teleport to="body">
      <div v-if="videoVisible" class="video-mask" @click.self="closeVideo">
        <div class="video-shell">
          <button type="button" class="video-close" aria-label="关闭" @click="closeVideo">✕</button>
          <video
            :src="videoUrl"
            class="video-player"
            controls
            autoplay
            playsinline
            referrerpolicy="no-referrer"
          ></video>
        </div>
      </div>
    </Teleport>

    <Teleport to="body">
      <div v-if="reportVisible" class="report-mask" @click.self="closeReport">
        <div class="report-shell" role="dialog" aria-modal="true" aria-label="AI简报">
          <div class="report-head">
            <span class="report-title" :title="reportTitle">{{ reportTitle }}</span>
            <button type="button" class="report-close" aria-label="关闭" @click="closeReport">✕</button>
          </div>
          <pre class="report-body">{{ reportText }}</pre>
          <div class="report-foot">
            <el-button @click="closeReport">关闭</el-button>
            <el-button
              type="primary"
              :icon="Download"
              :loading="reportDownloading"
              @click="downloadReport"
            >
              下载报告
            </el-button>
          </div>
        </div>
      </div>
    </Teleport>
  </div>
</template>

<script setup>
import { computed, onDeactivated, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import {
  ChatDotRound,
  Collection,
  CopyDocument,
  Download,
  Picture,
  Share,
  Star,
  TrendCharts,
  VideoPlay
} from '@element-plus/icons-vue'
import {
  createSimpleReport,
  downloadAIReport,
  exportRealtime,
  fetchAIReportDetail
} from '../api'
import { DEFAULT_PAGE_SIZES } from '../constants'
import {
  clampText,
  contentTypeMeta,
  downloadBlob,
  emotionMeta,
  formatCompactCount,
  formatDateTime,
  formatFullDateTime,
  highlightSegments,
  informationTypeMeta,
  parseKeywordTerms,
  siteInfo
} from '../utils/format'

const props = defineProps({
  articles: { type: Array, default: () => [] },
  total: { type: Number, default: 0 },
  page: { type: Number, default: 1 },
  pageSize: { type: Number, default: 50 },
  pageSizes: { type: Array, default: () => DEFAULT_PAGE_SIZES },
  loading: { type: Boolean, default: false },
  highlightTerms: { type: Array, default: () => [] },
  emptyText: { type: String, default: '暂无信息' },
  emptyTip: { type: String, default: '' },
  sortBy: { type: String, default: 'createdAt' },
  selectable: { type: Boolean, default: true },
  exportParams: { type: Object, default: null }
})

const emit = defineEmits(['update:page', 'update:pageSize'])

const EXPORT_FIELDS = [
  { key: 'title', label: '标题' },
  { key: 'text', label: '正文' },
  { key: 'name', label: '作者' },
  { key: 'source', label: '信息来源' },
  { key: 'contentType', label: '内容类型' },
  { key: 'informationType', label: '信息类型' },
  { key: 'address', label: '涉及地' },
  { key: 'emotion', label: '情感' },
  { key: 'createdAt', label: '发布时间' },
  { key: 'repostCount', label: '转发数' },
  { key: 'commentCount', label: '评论数' },
  { key: 'likeCount', label: '点赞数' },
  { key: 'followerCount', label: '粉丝数' },
  { key: 'collectCount', label: '收藏数' },
  { key: 'url', label: '链接' }
]

const avatarFailures = reactive(new Set())
const selectedKeys = reactive(new Set())
const exportVisible = ref(false)
const exporting = ref(false)
const exportFields = ref(EXPORT_FIELDS.map((field) => field.key))
const viewerVisible = ref(false)
const viewerImages = ref([])
const viewerIndex = ref(0)
const videoVisible = ref(false)
const videoUrl = ref('')
const videoFailures = reactive(new Set())
const aiRunning = reactive(new Set())
const reportVisible = ref(false)
const reportTitle = ref('')
const reportText = ref('')
const reportTaskId = ref(null)
const reportDownloading = ref(false)
let aiEpoch = 0

const globalTerms = computed(() => {
  const terms = new Set(props.highlightTerms || [])
  for (const article of props.articles) {
    const highlight = article?.highlight
    if (highlight && !Array.isArray(highlight)) {
      Object.keys(highlight).forEach((key) => terms.add(key))
    }
  }
  return [...terms].filter(Boolean)
})

function termsFor(row) {
  return globalTerms.value.length
    ? globalTerms.value
    : parseKeywordTerms(row.keywords || '')
}

function rowNumber(index) {
  return (props.page - 1) * props.pageSize + index + 1
}

function keyOf(row) {
  return row?.id || row?.url || ''
}

const selectedRows = computed(() => props.articles.filter((row) => selectedKeys.has(keyOf(row))))
const allSelected = computed(() => (
  props.articles.length > 0 && selectedRows.value.length === props.articles.length
))
const partiallySelected = computed(() => selectedRows.value.length > 0 && !allSelected.value)

function isSelected(row) {
  return selectedKeys.has(keyOf(row))
}

function toggleRow(row) {
  const key = keyOf(row)
  if (!key) return
  if (selectedKeys.has(key)) {
    selectedKeys.delete(key)
  } else {
    selectedKeys.add(key)
  }
}

function toggleAll(checked) {
  selectedKeys.clear()
  if (!checked) return
  props.articles.forEach((row) => {
    const key = keyOf(row)
    if (key) selectedKeys.add(key)
  })
}

function openExport() {
  if (!selectedRows.value.length) return
  exportVisible.value = true
}

function closeExport() {
  if (exporting.value) return
  exportVisible.value = false
}

onDeactivated(() => {
  exportVisible.value = false
  closeVideo()
  aiEpoch += 1
  closeReport()
})

function exportFileName() {
  return `文章导出_${formatDateTime(new Date()).replace(/[: -]/g, '')}.xlsx`
}

async function submitExport() {
  const ids = selectedRows.value.map((row) => row.id).filter(Boolean)
  if (!ids.length) {
    ElMessage.warning('选中的信息缺少文章ID，无法导出')
    return
  }
  exporting.value = true
  try {
    const blob = await exportRealtime({
      ...(props.exportParams || {}),
      scope: 'selected',
      ids,
      fields: [...exportFields.value]
    })
    downloadBlob(blob, exportFileName())
    ElMessage.success(`已导出 ${ids.length} 条信息`)
    exportVisible.value = false
    selectedKeys.clear()
  } catch (error) {
    ElMessage.error(error.message || '导出失败')
  } finally {
    exporting.value = false
  }
}

watch(() => props.articles, () => selectedKeys.clear())

function timeFor(row) {
  if (props.sortBy === 'crawlerTime') {
    return { label: '采集时间', value: formatFullDateTime(row.crawlerTime) }
  }
  return { label: '发布时间', value: formatFullDateTime(row.createdAt) }
}

function articleText(row) {
  const value = row.text || row.ocr || row.asr || ''
  return clampText(value, 420)
}

function articleImages(row) {
  if (!Array.isArray(row.imageList)) return []
  return [...new Set(row.imageList.filter((item) => typeof item === 'string' && item))]
}

const AUDIO_URL_PATTERN = /\.(mp3|m4a|aac|wav)(\?|$)/i

function articleVideos(row) {
  if (!Array.isArray(row.videoList)) return []
  return [...new Set(row.videoList.filter(
    (item) => typeof item === 'string' && item && !AUDIO_URL_PATTERN.test(item)
  ))]
}

function mediaProxyUrl(url) {
  return `/api/media/video?url=${encodeURIComponent(url)}`
}

function firstImage(row) {
  return articleImages(row)[0] || ''
}

function firstVideo(row) {
  return articleVideos(row)[0] || ''
}

function videoKey(row) {
  return keyOf(row) || firstVideo(row)
}

function handleVideoError(row) {
  videoFailures.add(videoKey(row))
}

function openVideoPreview(row) {
  const videos = articleVideos(row)
  if (!videos.length) return
  if (videoFailures.has(videoKey(row))) {
    if (articleImages(row).length) openImagePreview(row)
    return
  }
  videoUrl.value = mediaProxyUrl(videos[0])
  videoVisible.value = true
}

function closeVideo() {
  videoVisible.value = false
  videoUrl.value = ''
}

function openImagePreview(row) {
  const images = articleImages(row)
  if (!images.length) return
  viewerImages.value = images
  viewerIndex.value = 0
  viewerVisible.value = true
}

function titleSegments(row) {
  return highlightSegments(row.title || '无标题', termsFor(row))
}

function segmentsFor(row) {
  return highlightSegments(articleText(row), termsFor(row))
}

function occurrences(haystack, term) {
  if (!haystack || !term) return 0
  const source = haystack.toLowerCase()
  const target = term.toLowerCase()
  let count = 0
  let cursor = source.indexOf(target)
  while (cursor !== -1) {
    count += 1
    cursor = source.indexOf(target, cursor + target.length)
  }
  return count
}

function keywordStats(row) {
  const terms = termsFor(row)
  if (!terms.length) return []
  const haystack = `${row.title || ''}\n${row.text || ''}`
  return terms
    .map((term) => ({ term, count: occurrences(haystack, term) }))
    .filter((item) => item.count > 0)
}

function avatarKey(row) {
  return row.id || row.url || row.avatar
}

function handleAvatarError(row) {
  avatarFailures.add(avatarKey(row))
}

function handleImageError(event) {
  const img = event.target
  if (!img.dataset.retried && img.src.startsWith('http://')) {
    img.dataset.retried = '1'
    img.src = img.src.replace('http://', 'https://')
    return
  }
  img.style.display = 'none'
}

function openArticle(row) {
  if (row.url) window.open(row.url, '_blank', 'noopener')
}

async function copyLink(row) {
  if (!row.url) {
    ElMessage.warning('该信息没有原文链接')
    return
  }
  try {
    if (navigator.clipboard && window.isSecureContext) {
      await navigator.clipboard.writeText(row.url)
    } else {
      const textarea = document.createElement('textarea')
      textarea.value = row.url
      textarea.style.position = 'fixed'
      textarea.style.opacity = '0'
      document.body.appendChild(textarea)
      textarea.select()
      document.execCommand('copy')
      document.body.removeChild(textarea)
    }
    ElMessage.success('原文链接已复制')
  } catch {
    ElMessage.error('复制失败，请手动复制')
  }
}

function sleep(ms) {
  return new Promise((resolve) => setTimeout(resolve, ms))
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

async function pollAiReport(taskId, epoch) {
  const deadline = Date.now() + 5 * 60 * 1000
  while (Date.now() < deadline) {
    await sleep(3000)
    if (epoch !== aiEpoch) return null
    let detail
    try {
      detail = await fetchAIReportDetail(taskId)
    } catch (error) {
      if (error.status >= 400 && error.status < 500) throw error
      continue
    }
    if (!detail) continue
    if (detail.status === 2 || detail.status === 3) return detail
  }
  throw new Error('AI简报生成超时，请稍后在「AI报告下载」中查看')
}

function openReportDialog(detail) {
  reportTitle.value = detail.title || `AI简报 #${detail.id}`
  reportText.value = reportMarkdown(detail.document) || '报告内容为空'
  reportTaskId.value = detail.id
  reportVisible.value = true
}

function closeReport() {
  reportVisible.value = false
  reportTitle.value = ''
  reportText.value = ''
  reportTaskId.value = null
}

async function generateAIReport(row) {
  if (!row.id) {
    ElMessage.warning('该信息缺少文章ID，无法生成AI简报')
    return
  }
  const key = keyOf(row)
  if (aiRunning.has(key)) return
  aiRunning.add(key)
  const epoch = aiEpoch
  try {
    const task = await createSimpleReport(row.id)
    if (!task?.id) throw new Error('AI简报任务创建失败')
    ElMessage.info('AI简报生成中，通常需要数十秒，请稍候')
    const detail = await pollAiReport(task.id, epoch)
    if (!detail) return
    if (detail.status === 2) {
      openReportDialog(detail)
      ElMessage.success('AI简报已生成')
    } else {
      ElMessage.error(detail.errorMsg || 'AI简报生成失败')
    }
  } catch (error) {
    if (epoch === aiEpoch) {
      ElMessage.error(error.message || 'AI简报生成失败')
    }
  } finally {
    aiRunning.delete(key)
  }
}

async function downloadReport() {
  if (!reportTaskId.value) return
  reportDownloading.value = true
  try {
    const blob = await downloadAIReport(reportTaskId.value)
    const name = `${(reportTitle.value || 'AI简报').replace(/[\\/:*?"<>|]/g, '_')}.md`
    downloadBlob(blob, name)
  } catch (error) {
    ElMessage.error(error.message || '下载失败')
  } finally {
    reportDownloading.value = false
  }
}
</script>

<style scoped>
.article-feed {
  min-height: 200px;
}

.feed-toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px 4px;
  border-bottom: 1px solid #f0f4fa;
}

.sel-count {
  font-size: 12px;
  color: var(--text-muted);
}

.sel-spacer {
  flex: 1;
}

.row-check {
  margin-top: 4px;
  flex-shrink: 0;
}

.export-tip {
  margin-bottom: 12px;
  font-size: 12px;
  color: var(--text-muted);
}

.export-mask {
  position: fixed;
  inset: 0;
  z-index: 3000;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;
  background: rgba(17, 24, 39, 0.45);
}

.export-modal {
  display: flex;
  flex-direction: column;
  width: 560px;
  max-width: 100%;
  max-height: 82vh;
  overflow: hidden;
  background: #fff;
  border-radius: 14px;
  box-shadow: 0 18px 50px rgba(20, 52, 107, 0.24);
}

.export-modal-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 18px 24px 6px;
}

.export-modal-title {
  font-size: 16px;
  font-weight: 600;
}

.export-modal-close {
  padding: 2px;
  font-size: 15px;
  line-height: 1;
  color: var(--text-muted);
  cursor: pointer;
  background: transparent;
  border: 0;
}

.export-modal-close:hover {
  color: var(--text);
}

.export-modal-body {
  padding: 10px 24px 4px;
  overflow-y: auto;
}

.export-modal-foot {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  padding: 14px 24px 20px;
}

.field-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 2px 12px;
}

.article-card {
  display: flex;
  gap: 20px;
  padding: 16px 4px 18px;
  border-bottom: 1px solid #f0f4fa;
  transition: background 0.18s ease;
}

.article-card:last-of-type {
  border-bottom: none;
}

.article-card:hover {
  background: #fbfdff;
}

.article-main {
  display: flex;
  flex: 1;
  flex-direction: column;
  min-width: 0;
}

.article-head {
  display: flex;
  align-items: flex-start;
  gap: 7px;
}

.article-index {
  min-width: 24px;
  flex-shrink: 0;
  font-size: 15px;
  font-weight: 700;
  line-height: 24px;
  color: #2b3a55;
}

.type-tag {
  flex-shrink: 0;
  margin-top: 2px;
}

.address-tag {
  flex-shrink: 0;
  max-width: 180px;
  margin-top: 2px;
  overflow: hidden;
  font-size: 12px;
  line-height: 20px;
  color: #5b6b82;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.head-author {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  flex-shrink: 0;
  max-width: 240px;
  margin-top: 0;
  font-size: 15.5px;
  line-height: 24px;
  color: #5b6b82;
}

.head-avatar {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 20px;
  height: 20px;
  flex-shrink: 0;
  overflow: hidden;
  font-size: 10.5px;
  font-weight: 600;
  color: #fff;
  background: linear-gradient(135deg, #93b4f0, #5f8fe0);
  border-radius: 50%;
}

.head-avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.head-name {
  overflow: hidden;
  font-weight: 700;
  color: #18263c;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.article-title {
  display: -webkit-box;
  flex: 1;
  min-width: 0;
  overflow: hidden;
  font-size: 15.5px;
  font-weight: 700;
  line-height: 24px;
  color: #18263c;
  text-align: left;
  word-break: break-word;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
}

.article-title:hover {
  color: var(--brand);
}

.article-title :deep(.el-link__inner) {
  display: inline;
}

.emotion-tag {
  margin-left: auto;
  flex-shrink: 0;
}

.article-content {
  display: flex;
  gap: 12px;
  margin-top: 8px;
}

.article-thumb {
  position: relative;
  width: 104px;
  height: 74px;
  flex-shrink: 0;
  overflow: hidden;
  background: #f5f7fb;
  border: 1px solid #eef2f8;
  border-radius: 7px;
  cursor: pointer;
}

.article-thumb img,
.article-video video {
  position: relative;
  z-index: 1;
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.article-video {
  background: #0f1626;
}

.video-badge {
  position: absolute;
  top: 50%;
  left: 50%;
  z-index: 2;
  display: flex;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  color: #fff;
  background: rgba(15, 22, 38, 0.55);
  border: 1px solid rgba(255, 255, 255, 0.65);
  border-radius: 50%;
  transform: translate(-50%, -50%);
  pointer-events: none;
}

.video-badge .el-icon {
  margin-left: 1px;
  font-size: 15px;
}

.video-mask {
  position: fixed;
  inset: 0;
  z-index: 3100;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 32px;
  background: rgba(8, 12, 20, 0.78);
}

.video-shell {
  position: relative;
  max-width: min(1100px, 86vw);
  max-height: 84vh;
}

.video-player {
  display: block;
  max-width: 100%;
  max-height: 84vh;
  background: #000;
  border-radius: 10px;
  box-shadow: 0 24px 60px rgba(0, 0, 0, 0.45);
  outline: none;
}

.video-close {
  position: absolute;
  top: -14px;
  right: -14px;
  display: flex;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  font-size: 14px;
  color: #fff;
  cursor: pointer;
  background: rgba(30, 41, 59, 0.9);
  border: 1px solid rgba(255, 255, 255, 0.35);
  border-radius: 50%;
}

.video-close:hover {
  background: rgba(51, 65, 85, 0.95);
}

.report-mask {
  position: fixed;
  inset: 0;
  z-index: 3100;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 32px;
  background: rgba(8, 12, 20, 0.65);
}

.report-shell {
  display: flex;
  width: min(760px, 90vw);
  max-height: 82vh;
  flex-direction: column;
  overflow: hidden;
  background: #fff;
  border-radius: 12px;
  box-shadow: 0 24px 60px rgba(8, 15, 26, 0.35);
}

.report-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 14px 18px;
  border-bottom: 1px solid #eef2f8;
}

.report-title {
  overflow: hidden;
  font-size: 14px;
  font-weight: 600;
  color: #1f2d3d;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.report-close {
  flex-shrink: 0;
  padding: 0;
  font-size: 14px;
  color: #8a97ab;
  cursor: pointer;
  background: none;
  border: none;
}

.report-close:hover {
  color: #3b4b62;
}

.report-body {
  flex: 1;
  margin: 0;
  padding: 18px;
  overflow: auto;
  font-family: inherit;
  font-size: 13px;
  line-height: 1.8;
  color: #2c3a4d;
  white-space: pre-wrap;
  word-break: break-word;
}

.report-foot {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  padding: 12px 18px;
  background: #fafbfd;
  border-top: 1px solid #eef2f8;
}

.thumb-placeholder {
  position: absolute;
  top: 50%;
  left: 50%;
  z-index: 0;
  font-size: 20px;
  color: #c5cfdd;
  transform: translate(-50%, -50%);
}

.article-text {
  display: -webkit-box;
  flex: 1;
  margin: 0;
  overflow: hidden;
  font-size: 13px;
  line-height: 21px;
  color: #5b6b82;
  word-break: break-word;
  -webkit-line-clamp: 3;
  -webkit-box-orient: vertical;
}

.kw-row {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 9px;
}

.kw-chip {
  padding: 1px 8px;
  font-size: 11.5px;
  line-height: 18px;
  color: #3b4b62;
  background: #f4f6fa;
  border-radius: 5px;
}

.kw-chip b {
  margin-left: 1px;
  font-weight: 500;
  color: #8a97ab;
}

.article-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-top: 10px;
}

.metrics {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 16px;
  font-size: 12px;
  color: var(--text-muted);
}

.metric {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.metric .el-icon {
  font-size: 13px;
}

.metric.accent {
  color: #3d6fd8;
}

.article-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
  opacity: 0;
  transition: opacity 0.18s ease;
}

.action-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  padding: 0;
  font-size: 11px;
  font-weight: 600;
  line-height: 1;
  color: #fff;
  cursor: pointer;
  background: #9aa8bb;
  border: none;
  border-radius: 50%;
  transition: transform 0.15s ease, box-shadow 0.15s ease, opacity 0.15s ease;
}

.action-icon:hover {
  box-shadow: 0 3px 8px rgba(31, 45, 61, 0.24);
  transform: translateY(-1px);
}

.action-icon:disabled {
  cursor: default;
  opacity: 0.55;
  box-shadow: none;
  transform: none;
}

.action-icon .el-icon {
  font-size: 12px;
}

.action-ai {
  font-size: 8.5px;
  letter-spacing: 0.2px;
  background: linear-gradient(135deg, #4d8dff 0%, #7b61ff 55%, #a855f7 100%);
  box-shadow: 0 1px 4px rgba(88, 101, 242, 0.35);
}

.action-ai.running {
  animation: ai-pulse 1.2s ease-in-out infinite;
}

@keyframes ai-pulse {
  0%,
  100% {
    opacity: 1;
  }
  50% {
    opacity: 0.45;
  }
}

.action-article {
  background: #93a2b6;
}

.action-copy {
  background: #8d9bb0;
}

.article-card:hover .article-actions {
  opacity: 1;
}

.article-side {
  display: flex;
  width: 150px;
  flex-shrink: 0;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 6px;
  padding-top: 0;
  font-size: 11.5px;
  color: var(--text-muted);
  text-align: center;
}

.side-platform {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  font-size: 12px;
  font-weight: 500;
}

.side-logo {
  width: 12px;
  height: 12px;
  object-fit: contain;
}

.side-time {
  color: #9aa7b9;
  white-space: nowrap;
}

.side-setting {
  max-width: 100%;
  padding: 1px 7px;
  color: var(--brand);
  background: var(--brand-soft);
  border-radius: 999px;
}

.pagination-bar {
  display: flex;
  justify-content: flex-end;
  padding: 18px 0 8px;
}

.empty-tip {
  margin: 0;
  font-size: 12px;
  color: var(--text-muted);
}

.feed-skeleton {
  padding: 4px 0;
}

.skeleton-card {
  padding: 18px 0;
  border-bottom: 1px solid #f0f4fa;
}

.skeleton-line {
  height: 12px;
  margin: 10px 0;
  background: linear-gradient(90deg, #f2f5fa 25%, #e9eff8 37%, #f2f5fa 63%);
  background-size: 400% 100%;
  border-radius: 6px;
  animation: skeleton 1.4s ease infinite;
}

.skeleton-line.tall {
  height: 20px;
}

.w-30 {
  width: 30%;
}

.w-60 {
  width: 60%;
}

.w-70 {
  width: 70%;
}

.w-90 {
  width: 90%;
}

@keyframes skeleton {
  0% {
    background-position: 100% 50%;
  }
  100% {
    background-position: 0 50%;
  }
}

@media (max-width: 1440px) {
  .article-actions {
    opacity: 1;
  }
}

@media (max-width: 1180px) {
  .article-side {
    width: 132px;
  }
}
</style>