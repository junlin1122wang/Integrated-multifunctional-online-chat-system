<script setup lang="ts">
import { ElMessage } from 'element-plus'
import AppShell from '../components/AppShell.vue'
import { useShellData } from '../composables/useShellData'
import { api, extractErrorMessage, unwrap } from '../lib/api'
import { resolveAssetUrl } from '../lib/assets'

const {
  profile,
  friendRequests,
  groupJoinRequests,
  refreshShellData,
  requestBadgeCount,
  momentNoticeCount,
  interactionUnreadCount,
  changePresenceStatus,
  logout,
} = useShellData()

function formatFriendRequestStatus(status?: string | null) {
  switch (status) {
    case 'PENDING':
      return '待处理'
    case 'ACCEPTED':
      return '已接受'
    case 'REJECTED':
      return '已拒绝'
    case 'IGNORED':
      return '已忽略'
    default:
      return status || '未知'
  }
}

function formatGroupJoinRequestStatus(status?: string | null) {
  switch (status) {
    case 'PENDING':
      return '待处理'
    case 'APPROVED':
      return '已通过'
    case 'REJECTED':
      return '已拒绝'
    case 'CANCELED':
      return '已关闭'
    default:
      return status || '未知'
  }
}

async function acceptFriendRequest(requestId: number) {
  try {
    await unwrap(api.post(`/api/friends/requests/${requestId}/accept`))
    await refreshShellData()
    ElMessage.success('已接受好友申请。')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '接受好友申请失败。'))
  }
}

async function rejectFriendRequest(requestId: number) {
  try {
    await unwrap(api.post(`/api/friends/requests/${requestId}/reject`))
    await refreshShellData()
    ElMessage.success('已拒绝好友申请。')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '拒绝好友申请失败。'))
  }
}

async function ignoreFriendRequest(requestId: number) {
  try {
    await unwrap(api.post(`/api/friends/requests/${requestId}/ignore`))
    await refreshShellData()
    ElMessage.success('已忽略好友申请。')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '忽略好友申请失败。'))
  }
}

async function approveGroupJoinRequest(requestId: number) {
  try {
    await unwrap(api.post(`/api/groups/join-requests/${requestId}/approve`))
    await refreshShellData()
    ElMessage.success('已通过入群申请。')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '处理入群申请失败。'))
  }
}

async function rejectGroupJoinRequest(requestId: number) {
  try {
    await unwrap(api.post(`/api/groups/join-requests/${requestId}/reject`))
    await refreshShellData()
    ElMessage.success('已拒绝入群申请。')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '拒绝入群申请失败。'))
  }
}
</script>

<template>
  <AppShell
    :profile="profile"
    :request-count="requestBadgeCount()"
    :moment-notice-count="momentNoticeCount"
    :interaction-unread-count="interactionUnreadCount"
    @refresh="refreshShellData"
    @logout="logout"
    @change-status="changePresenceStatus"
  >
    <div class="workspace single-column">
      <section class="workspace-main wide">
        <div class="workspace-card">
          <div class="workspace-card-header">
            <div>
              <p class="workspace-kicker">好友申请</p>
              <h2>{{ friendRequests.length }} 条记录</h2>
            </div>
          </div>

          <div class="request-list">
            <article v-for="request in friendRequests" :key="request.id" class="request-row">
              <div class="contact-avatar">{{ request.fromNickname.slice(0, 1) }}</div>
              <div class="contact-copy">
                <strong>{{ request.fromNickname }}</strong>
                <p>@{{ request.fromUsername }}</p>
                <span>{{ request.verifyMessage }}</span>
              </div>
              <div class="request-status">{{ formatFriendRequestStatus(request.status) }}</div>
              <div class="contact-actions">
                <el-button size="small" type="primary" @click="acceptFriendRequest(request.id)">接受</el-button>
                <el-button size="small" @click="rejectFriendRequest(request.id)">拒绝</el-button>
                <el-button size="small" plain @click="ignoreFriendRequest(request.id)">忽略</el-button>
              </div>
            </article>
          </div>
        </div>

        <div class="workspace-card">
          <div class="workspace-card-header">
            <div>
              <p class="workspace-kicker">入群申请</p>
              <h2>{{ groupJoinRequests.length }} 条记录</h2>
            </div>
          </div>

          <div class="request-list">
            <article v-for="request in groupJoinRequests" :key="`group-request-${request.id}`" class="request-row">
              <div class="contact-avatar">
                <img v-if="request.applicantAvatarUrl" :src="resolveAssetUrl(request.applicantAvatarUrl)" alt="applicant avatar" class="avatar-image" />
                <template v-else>{{ request.applicantNickname.slice(0, 1) }}</template>
              </div>
              <div class="contact-copy">
                <strong>{{ request.applicantNickname }}</strong>
                <p>@{{ request.applicantUsername }} · 申请加入 {{ request.groupName }}</p>
                <span>{{ request.verifyMessage }}</span>
              </div>
              <div class="request-status">{{ formatGroupJoinRequestStatus(request.status) }}</div>
              <div class="contact-actions">
                <el-button v-if="request.status === 'PENDING'" size="small" type="primary" @click="approveGroupJoinRequest(request.id)">通过</el-button>
                <el-button v-if="request.status === 'PENDING'" size="small" @click="rejectGroupJoinRequest(request.id)">拒绝</el-button>
              </div>
            </article>
          </div>
        </div>
      </section>
    </div>
  </AppShell>
</template>
