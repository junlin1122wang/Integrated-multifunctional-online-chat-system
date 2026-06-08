<script setup lang="ts">
import { resolveAssetUrl } from '../lib/assets'
import type { Friend, MomentAudienceMode } from '../types'

defineProps<{
  content: string
  uploading?: boolean
  images: string[]
  audienceMode: MomentAudienceMode
  audienceUserIds: number[]
  friends: Friend[]
  draftUpdatedAt?: string | null
}>()

const emit = defineEmits<{
  'update:content': [value: string]
  'update:audienceMode': [value: MomentAudienceMode]
  'update:audienceUserIds': [value: number[]]
  upload: [event: Event]
  removeImage: [imageUrl: string]
  saveDraft: []
  clearDraft: []
  submit: []
}>()
</script>

<template>
  <section class="moment-composer-card">
    <div class="moment-composer-header">
      <div class="moment-composer-heading">
        <strong>发布朋友圈</strong>
        <span>支持文字与图片</span>
      </div>
      <div class="moment-draft-status">
        <span v-if="draftUpdatedAt">草稿已保存：{{ draftUpdatedAt.replace('T', ' ').slice(0, 16) }}</span>
        <button v-if="draftUpdatedAt" class="moment-draft-link" type="button" @click="emit('clearDraft')">清空草稿</button>
      </div>
    </div>
    <textarea
      :value="content"
      class="moment-composer-textarea"
      rows="4"
      placeholder="分享这一刻发生的事..."
      @input="emit('update:content', ($event.target as HTMLTextAreaElement).value)"
    />
    <div class="moment-composer-settings">
      <label class="moment-setting-field">
        <span>谁可以看</span>
        <select
          :value="audienceMode"
          class="moment-setting-select"
          @change="emit('update:audienceMode', ($event.target as HTMLSelectElement).value as MomentAudienceMode)"
        >
          <option value="ALL_FRIENDS">全部好友</option>
          <option value="INCLUDE_ONLY">谁可以看</option>
          <option value="EXCLUDE_LIST">谁不可以看</option>
        </select>
      </label>
      <label v-if="audienceMode !== 'ALL_FRIENDS'" class="moment-setting-field moment-setting-field-wide">
        <span>{{ audienceMode === 'INCLUDE_ONLY' ? '可见好友' : '不可见好友' }}</span>
        <el-select
          :model-value="audienceUserIds"
          multiple
          filterable
          collapse-tags
          collapse-tags-tooltip
          placeholder="请选择好友"
          @update:model-value="emit('update:audienceUserIds', ($event as number[]) || [])"
        >
          <el-option
            v-for="friend in friends"
            :key="friend.userId"
            :label="friend.remark || friend.nickname"
            :value="friend.userId"
          />
        </el-select>
      </label>
    </div>
    <div v-if="images.length" class="moment-grid compact">
      <div v-for="image in images" :key="image" class="moment-image-tile">
        <img :src="resolveAssetUrl(image)" alt="moment upload preview" class="moment-image" />
        <button class="moment-image-remove" type="button" @click="emit('removeImage', image)">移除</button>
      </div>
    </div>
    <div class="moment-composer-actions">
      <label class="moment-upload">
        <input type="file" accept="image/*" multiple hidden @change="emit('upload', $event)" />
        <span>{{ uploading ? '上传中...' : '添加图片' }}</span>
      </label>
      <button class="moment-save-draft" type="button" @click="emit('saveDraft')">存草稿</button>
      <button class="moment-submit" @click="emit('submit')">发布动态</button>
    </div>
  </section>
</template>
