<script setup lang="ts">
import { formatServerTime } from '../lib/time'
import { resolveAssetUrl } from '../lib/assets'
import type { MomentPost } from '../types'

defineProps<{
  moment: MomentPost
  commentDraft?: string
}>()

const emit = defineEmits<{
  like: [postId: number]
  unlike: [postId: number]
  delete: [postId: number]
  togglePin: [postId: number, nextPinned: boolean]
  deleteComment: [postId: number, commentId: number]
  submitComment: [postId: number]
  viewAuthor: [authorId: number]
  'update:commentDraft': [value: string]
}>()

function likeLabel(moment: MomentPost) {
  return moment.likeSummary.likedByCurrentUser ? '取消赞' : '点赞'
}
</script>

<template>
  <article class="moment-card">
    <header class="moment-card-header">
      <button class="moment-author" @click="emit('viewAuthor', moment.author.id)">
        <div class="moment-avatar">{{ moment.author.nickname.slice(0, 1) }}</div>
        <div>
          <strong>
            {{ moment.author.nickname }}
            <i v-if="moment.pinned" class="pin-chip">置顶</i>
          </strong>
          <p>@{{ moment.author.username }} · {{ formatServerTime(moment.createdAt, 'MM-DD HH:mm') }}</p>
        </div>
      </button>
      <div v-if="moment.ownedByCurrentUser" class="moment-card-owner-actions">
        <button class="moment-pin-button" type="button" @click="emit('togglePin', moment.id, !moment.pinned)">
          {{ moment.pinned ? '取消置顶' : '置顶' }}
        </button>
        <button class="moment-delete" @click="emit('delete', moment.id)">删除</button>
      </div>
    </header>

    <p class="moment-content">{{ moment.content }}</p>

    <div v-if="moment.images.length" class="moment-grid">
      <img
        v-for="image in moment.images"
        :key="image.id"
        :src="resolveAssetUrl(image.imageUrl)"
        alt="moment image"
        class="moment-image"
      />
    </div>

    <div class="moment-actions">
      <button v-if="!moment.likeSummary.likedByCurrentUser" @click="emit('like', moment.id)">{{ likeLabel(moment) }}</button>
      <button v-else @click="emit('unlike', moment.id)">{{ likeLabel(moment) }}</button>
      <span v-if="moment.likeSummary.count">
        {{ moment.likeSummary.users.map((item) => item.nickname).join('、') }} 觉得很赞
      </span>
    </div>

    <div v-if="moment.comments.length" class="moment-comments">
      <div v-for="comment in moment.comments" :key="comment.id" class="moment-comment">
        <strong>{{ comment.author.nickname }}</strong>
        <div class="moment-comment-body">
          <span>{{ comment.content }}</span>
          <div class="moment-comment-meta">
            <time>{{ formatServerTime(comment.createdAt, 'MM-DD HH:mm:ss') }}</time>
            <button
              v-if="comment.deletableByCurrentUser"
              class="moment-comment-delete"
              @click="emit('deleteComment', moment.id, comment.id)"
            >
              删除
            </button>
          </div>
        </div>
      </div>
    </div>

    <div class="moment-comment-composer">
      <input
        :value="commentDraft || ''"
        class="moment-comment-input"
        placeholder="写下你的评论..."
        @input="emit('update:commentDraft', ($event.target as HTMLInputElement).value)"
        @keydown.enter.prevent="emit('submitComment', moment.id)"
      />
      <button @click="emit('submitComment', moment.id)">发送</button>
    </div>
  </article>
</template>
