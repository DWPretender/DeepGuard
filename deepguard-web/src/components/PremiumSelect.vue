<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'

const props = defineProps({
  modelValue: { type: String, default: '' },
  options: { type: Array, default: () => [] },
  disabled: { type: Boolean, default: false },
  loading: { type: Boolean, default: false },
  placeholder: { type: String, default: '' },
  ariaLabel: { type: String, default: '' }
})

const emit = defineEmits(['update:modelValue', 'change'])

const root = ref(null)
const trigger = ref(null)
const open = ref(false)
const activeIndex = ref(-1)

const selectedOption = computed(() =>
  props.options.find(option => option.value === props.modelValue) || null
)

const enabledOptions = computed(() => props.options.filter(option => !option.disabled))

function closeMenu() {
  open.value = false
  activeIndex.value = -1
}

function openMenu() {
  if (props.disabled || props.loading || !props.options.length) return
  open.value = true

  const index = enabledOptions.value.findIndex(option => option.value === props.modelValue)
  activeIndex.value = index >= 0 ? index : 0
}

function toggleMenu() {
  if (open.value) closeMenu()
  else openMenu()
}

function selectOption(option) {
  if (!option || option.disabled) return

  if (option.value !== props.modelValue) {
    emit('update:modelValue', option.value)
    emit('change', option.value, option)
  }

  closeMenu()
  nextTick(() => trigger.value?.focus())
}

function moveActive(delta) {
  if (!open.value) openMenu()
  if (!enabledOptions.value.length) return

  const count = enabledOptions.value.length
  activeIndex.value = (activeIndex.value + delta + count) % count
}

function selectActive() {
  if (!open.value) {
    openMenu()
    return
  }

  selectOption(enabledOptions.value[activeIndex.value])
}

function handleDocumentPointerDown(event) {
  if (!root.value?.contains(event.target)) closeMenu()
}

onMounted(() => document.addEventListener('pointerdown', handleDocumentPointerDown))
onBeforeUnmount(() => document.removeEventListener('pointerdown', handleDocumentPointerDown))
</script>

<template>
  <div ref="root" class="premium-select" :class="{ open, disabled }">
    <button
      ref="trigger"
      type="button"
      class="select-trigger"
      :disabled="disabled || loading"
      :aria-expanded="open"
      :aria-label="ariaLabel"
      aria-haspopup="listbox"
      @click="toggleMenu"
      @keydown.down.prevent="moveActive(1)"
      @keydown.up.prevent="moveActive(-1)"
      @keydown.enter.prevent="selectActive"
      @keydown.space.prevent="selectActive"
      @keydown.esc.prevent="closeMenu"
    >
      <span class="selected-copy">
        <template v-if="loading">
          <span class="selected-label muted">Loading…</span>
        </template>
        <template v-else-if="selectedOption">
          <span class="selected-label">{{ selectedOption.label }}</span>
          <span v-if="selectedOption.meta" class="selected-meta">{{ selectedOption.meta }}</span>
        </template>
        <span v-else class="selected-label muted">{{ placeholder }}</span>
      </span>

      <span class="chevron" aria-hidden="true">
        <svg viewBox="0 0 20 20" width="18" height="18" fill="none">
          <path d="M5.75 7.5 10 11.75 14.25 7.5" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"/>
        </svg>
      </span>
    </button>

    <transition name="select-pop">
      <div v-if="open" class="select-menu" role="listbox">
        <button
          v-for="(option, index) in enabledOptions"
          :key="option.value"
          type="button"
          class="select-option"
          :class="{
            selected: option.value === modelValue,
            active: index === activeIndex
          }"
          role="option"
          :aria-selected="option.value === modelValue"
          @mouseenter="activeIndex = index"
          @click="selectOption(option)"
        >
          <span class="option-copy">
            <span class="option-label">{{ option.label }}</span>
            <span v-if="option.caption" class="option-caption">{{ option.caption }}</span>
          </span>

          <span v-if="option.meta" class="option-meta">{{ option.meta }}</span>

          <span v-if="option.value === modelValue" class="check-mark" aria-hidden="true">
            <svg viewBox="0 0 20 20" width="17" height="17" fill="none">
              <path d="m5.5 10.25 2.75 2.75 6.25-6.25" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"/>
            </svg>
          </span>
        </button>
      </div>
    </transition>
  </div>
</template>

<style scoped>
.premium-select {
  position: relative;
  width: 100%;
  font-family: var(--deepguard-font);
}

.select-trigger {
  width: 100%;
  min-height: 58px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  padding: 10px 13px 10px 16px;
  border: 1px solid #dbe1e7;
  border-radius: 14px;
  background: linear-gradient(180deg, #ffffff 0%, #fbfcfd 100%);
  color: var(--text);
  font-family: var(--deepguard-font);
  text-align: left;
  cursor: pointer;
  outline: none;
  box-shadow: 0 1px 1px rgba(17, 24, 39, 0.02), inset 0 1px 0 rgba(255,255,255,.75);
  transition: border-color .16s ease, box-shadow .16s ease, transform .16s ease, background .16s ease;
}

.select-trigger:hover:not(:disabled) {
  border-color: #c3ccd5;
  background: #fff;
}

.premium-select.open .select-trigger,
.select-trigger:focus-visible {
  border-color: #9aa6b2;
  box-shadow: 0 0 0 4px rgba(30, 41, 52, .07), 0 8px 24px rgba(17, 24, 39, .06);
}

.select-trigger:disabled {
  cursor: not-allowed;
  opacity: .58;
}

.selected-copy {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.selected-label,
.option-label {
  color: #18212a;
  font-family: var(--deepguard-font);
  font-size: 14px;
  font-weight: 650;
  line-height: 1.28;
  letter-spacing: -.12px;
}

.selected-label.muted {
  color: #8b95a1;
  font-weight: 550;
}

.selected-meta,
.option-meta,
.option-caption {
  font-family: var(--deepguard-font);
  color: #7a8591;
  font-size: 10.5px;
  font-weight: 520;
  line-height: 1.25;
}

.selected-meta {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.chevron {
  width: 30px;
  height: 30px;
  flex: 0 0 auto;
  display: grid;
  place-items: center;
  border-radius: 9px;
  background: #f4f6f8;
  color: #5c6670;
  transition: transform .16s ease, background .16s ease;
}

.premium-select.open .chevron {
  transform: rotate(180deg);
  background: #eef1f4;
}

.select-menu {
  position: absolute;
  z-index: 1000;
  top: calc(100% + 8px);
  left: 0;
  width: 100%;
  min-width: 280px;
  max-height: 340px;
  overflow-y: auto;
  padding: 7px;
  border: 1px solid rgba(213, 220, 227, .95);
  border-radius: 15px;
  background: rgba(255, 255, 255, .98);
  box-shadow: 0 22px 50px rgba(18, 27, 36, .14), 0 3px 10px rgba(18, 27, 36, .06);
  backdrop-filter: blur(18px);
}

.select-option {
  width: 100%;
  min-height: 54px;
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto 20px;
  align-items: center;
  gap: 10px;
  padding: 9px 10px 9px 11px;
  border: 0;
  border-radius: 11px;
  background: transparent;
  color: var(--text);
  font-family: var(--deepguard-font);
  text-align: left;
  cursor: pointer;
  transition: background .12s ease;
}

.select-option.active,
.select-option:hover {
  background: #f4f6f8;
}

.select-option.selected {
  background: #eef2f5;
}

.option-copy {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.option-label,
.option-caption {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.option-meta {
  max-width: 150px;
  padding: 5px 7px;
  border-radius: 999px;
  background: #f0f3f5;
  color: #5e6872;
  white-space: nowrap;
}

.check-mark {
  display: grid;
  place-items: center;
  color: #1c2630;
}

.select-pop-enter-active,
.select-pop-leave-active {
  transition: opacity .12s ease, transform .12s ease;
  transform-origin: top center;
}

.select-pop-enter-from,
.select-pop-leave-to {
  opacity: 0;
  transform: translateY(-4px) scale(.99);
}

@media (max-width: 640px) {
  .select-menu {
    min-width: 100%;
  }

  .select-option {
    grid-template-columns: minmax(0, 1fr) auto 20px;
  }

  .option-meta {
    max-width: 110px;
  }
}
</style>
