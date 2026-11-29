<template>
  <div class="segmented" :class="`segmented-${size}`">
    <button
      v-for="option in options"
      :key="String(option.value)"
      type="button"
      class="seg-item"
      :class="{ active: option.value === modelValue }"
      @click="select(option.value)"
    >
      {{ option.label }}
    </button>
  </div>
</template>

<script setup>
const props = defineProps({
  options: { type: Array, default: () => [] },
  modelValue: { type: [String, Number, Boolean], default: null },
  size: { type: String, default: 'default' }
})

const emit = defineEmits(['update:modelValue', 'change'])

function select(value) {
  if (value === props.modelValue) return
  emit('update:modelValue', value)
  emit('change', value)
}
</script>

<style scoped>
.segmented {
  display: inline-flex;
  flex-shrink: 0;
}

.seg-item {
  height: 32px;
  padding: 0 15px;
  font-size: 13px;
  color: var(--text-secondary);
  white-space: nowrap;
  background: #fff;
  border: 1px solid var(--border);
  border-left: 0;
  cursor: pointer;
  transition: color 0.16s ease, background 0.16s ease, border-color 0.16s ease;
}

.seg-item:first-child {
  border-left: 1px solid var(--border);
  border-radius: 6px 0 0 6px;
}

.seg-item:last-child {
  border-radius: 0 6px 6px 0;
}

.seg-item:hover {
  color: var(--brand);
}

.seg-item.active {
  position: relative;
  z-index: 1;
  color: var(--brand);
  background: #eef4ff;
  border-color: var(--brand);
  box-shadow: 0 0 0 1px var(--brand) inset;
}

.segmented-small .seg-item {
  height: 28px;
  padding: 0 11px;
  font-size: 12px;
}
</style>