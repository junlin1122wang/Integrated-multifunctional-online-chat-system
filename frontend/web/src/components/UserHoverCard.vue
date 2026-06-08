<script setup lang="ts">
import { computed } from 'vue'
import { resolveAssetUrl } from '../lib/assets'

type HoverCardUser = {
  userId?: number | null
  username?: string | null
  nickname: string
  avatarUrl?: string | null
  signature?: string | null
  statusLabel?: string | null
  subtitle?: string | null
}

const props = defineProps<{
  user: HoverCardUser
  primaryActionLabel?: string
  secondaryActionLabel?: string
}>()

const emit = defineEmits<{
  primaryAction: []
  secondaryAction: []
}>()

const signatureText = computed(() => props.user.signature?.trim() || '这个人还没有填写签名。')
</script>

<template>
  <el-popover
    trigger="hover"
    placement="right-start"
    :width="260"
    :show-after="90"
    :hide-after="180"
    popper-class="user-hover-card-popper"
  >
    <template #reference>
      <slot />
    </template>

    <div class="user-hover-card">
      <div class="user-hover-card-header">
        <div class="user-hover-card-avatar">
          <img v-if="user.avatarUrl" :src="resolveAssetUrl(user.avatarUrl)" alt="user avatar preview" class="avatar-image" />
          <template v-else>{{ user.nickname.slice(0, 1) }}</template>
        </div>
        <div class="user-hover-card-copy">
          <strong>{{ user.nickname }}</strong>
          <span v-if="user.username">@{{ user.username }}</span>
          <small v-if="user.subtitle">{{ user.subtitle }}</small>
          <em v-if="user.statusLabel">{{ user.statusLabel }}</em>
        </div>
      </div>

      <p class="user-hover-card-signature">{{ signatureText }}</p>

      <div v-if="primaryActionLabel || secondaryActionLabel" class="user-hover-card-actions">
        <button v-if="primaryActionLabel" class="user-hover-card-button primary" type="button" @click="emit('primaryAction')">
          {{ primaryActionLabel }}
        </button>
        <button v-if="secondaryActionLabel" class="user-hover-card-button" type="button" @click="emit('secondaryAction')">
          {{ secondaryActionLabel }}
        </button>
      </div>
    </div>
  </el-popover>
</template>

<style>
.user-hover-card-popper.el-popper {
  padding: 0;
  border-radius: 22px;
  border: 1px solid rgba(84, 110, 145, 0.14);
  overflow: hidden;
  background: rgba(255, 255, 255, 0.98);
  box-shadow: 0 22px 48px rgba(20, 34, 56, 0.18);
}

.user-hover-card {
  padding: 16px;
  display: grid;
  gap: 14px;
}

.user-hover-card-header {
  display: flex;
  align-items: center;
  gap: 14px;
}

.user-hover-card-avatar {
  width: 68px;
  height: 68px;
  border-radius: 20px;
  display: grid;
  place-items: center;
  overflow: hidden;
  background: linear-gradient(135deg, #d9e8ff, #bdd5ff);
  color: #315fae;
  font-size: 24px;
  font-weight: 700;
  flex-shrink: 0;
}

.user-hover-card-copy {
  min-width: 0;
  display: grid;
  gap: 4px;
}

.user-hover-card-copy strong {
  font-size: 16px;
  color: #182434;
}

.user-hover-card-copy span,
.user-hover-card-copy small {
  color: #647488;
  font-size: 12px;
  line-height: 1.5;
}

.user-hover-card-copy small {
  display: block;
}

.user-hover-card-copy em {
  justify-self: start;
  padding: 3px 10px;
  border-radius: 999px;
  font-style: normal;
  font-size: 11px;
  color: #2d74ff;
  background: rgba(45, 116, 255, 0.1);
}

.user-hover-card-signature {
  margin: 0;
  color: #334155;
  font-size: 13px;
  line-height: 1.65;
  white-space: pre-wrap;
  word-break: break-word;
}

.user-hover-card-actions {
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
}

.user-hover-card-button {
  border: 1px solid rgba(45, 116, 255, 0.14);
  border-radius: 14px;
  background: rgba(45, 116, 255, 0.08);
  color: #235ed2;
  padding: 9px 12px;
  cursor: pointer;
}

.user-hover-card-button.primary {
  background: linear-gradient(135deg, #2d74ff, #4b8cff);
  border-color: transparent;
  color: white;
}
</style>
