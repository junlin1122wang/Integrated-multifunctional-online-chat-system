<script setup lang="ts">
import { ArrowDown, ArrowUp, Calendar, ChatDotRound, CollectionTag, Search, UserFilled } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import AppShell from '../components/AppShell.vue'
import { useShellData } from '../composables/useShellData'
import { resolveAssetUrl } from '../lib/assets'
import { api, extractErrorMessage, unwrap } from '../lib/api'
import { formatServerTime } from '../lib/time'
import type {
  Conversation,
  GroupCheckInSummary,
  GroupEssenceRow,
  GroupMember,
  GroupPoll,
  GroupSearchResult,
  GroupSummary,
} from '../types'

type GroupToolPanelKey = 'notice' | 'checkin' | 'polls' | 'essence'

const router = useRouter()
const {
  profile,
  refreshShellData,
  requestBadgeCount,
  momentNoticeCount,
  interactionUnreadCount,
  changePresenceStatus,
  logout,
} = useShellData()

const loading = ref(false)
const conversations = ref<Conversation[]>([])
const selectedGroupConversationId = ref<number | null>(null)
const loadingGroupDetail = ref(false)
const selectedGroup = ref<GroupSummary | null>(null)
const selectedMembers = ref<GroupMember[]>([])
const selectedCheckIn = ref<GroupCheckInSummary | null>(null)
const selectedPolls = ref<GroupPoll[]>([])
const selectedEssences = ref<GroupEssenceRow[]>([])
const activeGroupToolPanel = ref<GroupToolPanelKey | null>(null)
const groupToolsCollapsed = ref(true)
const groupSearchKeyword = ref('')
const groupSearchResults = ref<GroupSearchResult[]>([])
const searchingGroups = ref(false)

const groupConversations = computed(() => conversations.value.filter((item) => item.type === 'GROUP'))
const selectedConversation = computed(() =>
  groupConversations.value.find((item) => item.id === selectedGroupConversationId.value) ?? null,
)

function formatGroupRelationStatus(status: GroupSearchResult['relationStatus']) {
  switch (status) {
    case 'JOINED':
      return '已加入'
    case 'PENDING':
      return '待审核'
    default:
      return '可申请'
  }
}

async function loadGroupDetail(conversation: Conversation) {
  activeGroupToolPanel.value = null
  if (!conversation.groupId) {
    selectedGroup.value = null
    selectedMembers.value = []
    selectedCheckIn.value = null
    selectedPolls.value = []
    selectedEssences.value = []
    return
  }
  loadingGroupDetail.value = true
  try {
    const [group, members, checkIn, polls, essences] = await Promise.all([
      unwrap<GroupSummary>(api.get(`/api/groups/${conversation.groupId}`)),
      unwrap<GroupMember[]>(api.get(`/api/groups/${conversation.groupId}/members`)),
      unwrap<GroupCheckInSummary>(api.get(`/api/groups/${conversation.groupId}/check-ins/today`)).catch(() => null),
      unwrap<GroupPoll[]>(api.get(`/api/groups/${conversation.groupId}/polls`)).catch(() => []),
      unwrap<GroupEssenceRow[]>(api.get(`/api/groups/${conversation.groupId}/essences`)).catch(() => []),
    ])
    selectedGroup.value = group
    selectedMembers.value = members
    selectedCheckIn.value = checkIn
    selectedPolls.value = polls
    selectedEssences.value = essences
    selectedGroupConversationId.value = conversation.id
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '加载群聊详情失败。'))
  } finally {
    loadingGroupDetail.value = false
  }
}

async function loadGroups() {
  loading.value = true
  try {
    conversations.value = await unwrap<Conversation[]>(api.get('/api/conversations'))
    const selectedGroupConversation = selectedGroupConversationId.value
      ? conversations.value.find((item) => item.id === selectedGroupConversationId.value && item.type === 'GROUP')
      : null
    const firstGroup = conversations.value.find((item) => item.type === 'GROUP')
    if (selectedGroupConversation) {
      await loadGroupDetail(selectedGroupConversation)
    } else if (firstGroup) {
      await loadGroupDetail(firstGroup)
    } else {
      selectedGroupConversationId.value = null
      selectedGroup.value = null
      selectedMembers.value = []
      selectedCheckIn.value = null
      selectedPolls.value = []
      selectedEssences.value = []
      activeGroupToolPanel.value = null
    }
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '加载群聊列表失败。'))
  } finally {
    loading.value = false
  }
}

async function refreshPage() {
  await refreshShellData()
  await loadGroups()
  if (groupSearchKeyword.value.trim()) {
    await runGroupSearch()
  }
}

function openConversation(conversationId: number) {
  void router.push({ path: '/chat', query: { conversationId: String(conversationId) } })
}

async function runGroupSearch() {
  const keyword = groupSearchKeyword.value.trim()
  if (!keyword) {
    groupSearchResults.value = []
    return
  }
  searchingGroups.value = true
  try {
    groupSearchResults.value = await unwrap<GroupSearchResult[]>(api.get('/api/groups/search', {
      params: { keyword, limit: 20 },
    }))
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '搜索群聊失败。'))
  } finally {
    searchingGroups.value = false
  }
}

async function submitGroupJoinRequest(result: GroupSearchResult) {
  if (result.relationStatus !== 'NONE') {
    if (result.relationStatus === 'JOINED') {
      openConversation(result.conversationId)
    }
    return
  }
  const { value } = await ElMessageBox.prompt(`给“${result.groupName}”留一句入群说明。`, '申请加入群聊', {
    inputValue: '你好，我想加入这个群聊。',
    confirmButtonText: '发送申请',
    cancelButtonText: '取消',
  })
  try {
    await unwrap(api.post(`/api/groups/${result.id}/join-requests`, {
      verifyMessage: value ?? '你好，我想加入这个群聊。',
    }))
    await Promise.all([refreshPage(), runGroupSearch()])
    ElMessage.success('入群申请已发送。')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '发送入群申请失败。'))
  }
}

function toggleGroupToolPanel(panel: GroupToolPanelKey) {
  activeGroupToolPanel.value = activeGroupToolPanel.value === panel ? null : panel
}

function toggleGroupToolsCollapsed() {
  groupToolsCollapsed.value = !groupToolsCollapsed.value
}

onMounted(() => {
  void loadGroups()
})
</script>

<template>
  <AppShell
    :profile="profile"
    :request-count="requestBadgeCount()"
    :moment-notice-count="momentNoticeCount"
    :interaction-unread-count="interactionUnreadCount"
    @refresh="refreshPage"
    @logout="logout"
    @change-status="changePresenceStatus"
  >
    <div class="workspace">
      <section class="workspace-sidebar">
        <div class="workspace-card">
          <div class="workspace-card-header">
            <div>
              <p class="workspace-kicker">群聊</p>
              <h2>{{ groupConversations.length }} 个群会话</h2>
            </div>
          </div>

          <div class="contacts-guide-card">
            <strong>群搜索</strong>
            <span>输入群名称即可查找群聊，已加入的群可以直接打开，未加入的群可以发送入群申请。</span>
            <el-input
              v-model="groupSearchKeyword"
              :prefix-icon="Search"
              placeholder="搜索群名称"
              clearable
              class="contacts-search-input"
              @input="runGroupSearch"
            />
          </div>

          <div v-if="groupSearchKeyword.trim()" v-loading="searchingGroups" class="contact-list">
            <div v-for="result in groupSearchResults" :key="`group-search-${result.id}`" class="contact-row group-entry">
              <div class="contact-avatar">
                <img v-if="result.groupAvatar" :src="resolveAssetUrl(result.groupAvatar)" alt="group avatar" class="avatar-image" />
                <template v-else>{{ result.groupName.slice(0, 1) }}</template>
              </div>
              <div class="contact-copy">
                <strong>{{ result.groupName }}</strong>
                <p>{{ result.ownerNickname }} · {{ result.memberCount }} 位成员</p>
                <span>{{ result.notice || '群主暂时还没有写群公告。' }}</span>
              </div>
              <div class="contact-actions">
                <el-button
                  size="small"
                  type="primary"
                  :plain="result.relationStatus !== 'NONE'"
                  :disabled="result.relationStatus === 'PENDING'"
                  @click="submitGroupJoinRequest(result)"
                >
                  {{ result.relationStatus === 'JOINED' ? '打开群聊' : formatGroupRelationStatus(result.relationStatus) }}
                </el-button>
              </div>
            </div>
            <el-empty v-if="!searchingGroups && !groupSearchResults.length" description="没有找到匹配的群聊。" />
          </div>

          <div v-loading="loading" class="contact-list">
            <button
              v-for="conversation in groupConversations"
              :key="conversation.id"
              class="contact-row group-entry"
              :class="{ active: conversation.id === selectedGroupConversationId }"
              @click="loadGroupDetail(conversation)"
            >
              <div class="contact-avatar">
                <img v-if="conversation.avatarUrl" :src="resolveAssetUrl(conversation.avatarUrl)" alt="group avatar" class="avatar-image" />
                <template v-else>{{ conversation.title.slice(0, 1) }}</template>
              </div>
              <div class="contact-copy">
                <strong>{{ conversation.title }}</strong>
                <p>{{ conversation.lastMessagePreview || '还没有群消息。' }}</p>
              </div>
              <div class="request-status">
                {{ formatServerTime(conversation.lastMessageTime, 'MM-DD HH:mm') }}
              </div>
            </button>
          </div>
        </div>
      </section>

      <section class="workspace-main">
        <div class="workspace-card group-tools-panel" v-loading="loadingGroupDetail">
          <div class="workspace-card-header workspace-card-header-sidebar">
            <div class="workspace-title-block">
              <p class="workspace-kicker">群工具</p>
              <h2>{{ selectedConversation?.title || '请选择一个群聊' }}</h2>
            </div>
            <div class="group-tools-header-actions">
              <el-button
                type="primary"
                :icon="ChatDotRound"
                :disabled="!selectedConversation"
                @click="selectedConversation && openConversation(selectedConversation.id)"
              >
                打开群会话
              </el-button>
              <el-button
                v-if="selectedConversation && selectedGroup"
                class="chat-header-toggle group-tools-toggle"
                text
                type="primary"
                :icon="groupToolsCollapsed ? ArrowDown : ArrowUp"
                :aria-expanded="!groupToolsCollapsed"
                @click="toggleGroupToolsCollapsed"
              >
                {{ groupToolsCollapsed ? '展开群组栏' : '收起群组栏' }}
              </el-button>
            </div>
          </div>

          <div v-if="selectedConversation && selectedGroup" class="group-tools-toolbar" :class="{ collapsed: groupToolsCollapsed }">
            <div class="group-tools-content">
              <div class="group-tools-summary group-tools-summary-static">
                <article class="group-tool-card">
                  <div class="group-tool-card-title">
                    <UserFilled />
                    <strong>群成员昵称</strong>
                  </div>
                  <p>共 {{ selectedMembers.length }} 位成员，进入群会话后点右上角“成员”即可修改自己的群昵称，管理员还能修改其他成员昵称。</p>
                  <div class="group-detail-strip">
                    <div class="group-detail-block">
                      <strong>{{ selectedMembers.length }}</strong>
                      <span>群成员</span>
                    </div>
                    <div class="group-detail-block">
                      <strong>{{ selectedPolls.length }}</strong>
                      <span>群投票</span>
                    </div>
                    <div class="group-detail-block">
                      <strong>{{ selectedEssences.length }}</strong>
                      <span>群精华</span>
                    </div>
                  </div>
                  <el-button plain @click="openConversation(selectedConversation.id)">去群成员面板</el-button>
                </article>
              </div>

              <section class="group-panel-strip">
                <button
                  class="group-panel-chip"
                  :class="{ active: activeGroupToolPanel === 'notice' }"
                  data-panel="notice"
                  type="button"
                  :aria-expanded="activeGroupToolPanel === 'notice'"
                  @click="toggleGroupToolPanel('notice')"
                >
                  <ChatDotRound class="group-panel-chip-icon" />
                  <div class="group-panel-chip-copy">
                    <strong>群公告</strong>
                    <span>{{ selectedGroup.notice ? '查看或编辑当前群公告' : '暂无群公告，点击查看' }}</span>
                  </div>
                </button>
                <button
                  class="group-panel-chip"
                  :class="{ active: activeGroupToolPanel === 'checkin' }"
                  data-panel="checkin"
                  type="button"
                  :aria-expanded="activeGroupToolPanel === 'checkin'"
                  @click="toggleGroupToolPanel('checkin')"
                >
                  <Calendar class="group-panel-chip-icon" />
                  <div class="group-panel-chip-copy">
                    <strong>今日签到</strong>
                    <span>{{ selectedCheckIn ? `${selectedCheckIn.todayCount} 人已签到` : '点击查看今日签到' }}</span>
                  </div>
                </button>
                <button
                  class="group-panel-chip"
                  :class="{ active: activeGroupToolPanel === 'polls' }"
                  data-panel="polls"
                  type="button"
                  :aria-expanded="activeGroupToolPanel === 'polls'"
                  @click="toggleGroupToolPanel('polls')"
                >
                  <CollectionTag class="group-panel-chip-icon" />
                  <div class="group-panel-chip-copy">
                    <strong>群投票</strong>
                    <span>{{ selectedPolls.length ? `${selectedPolls.length} 个投票` : '点击查看投票入口' }}</span>
                  </div>
                </button>
                <button
                  class="group-panel-chip"
                  :class="{ active: activeGroupToolPanel === 'essence' }"
                  data-panel="essence"
                  type="button"
                  :aria-expanded="activeGroupToolPanel === 'essence'"
                  @click="toggleGroupToolPanel('essence')"
                >
                  <CollectionTag class="group-panel-chip-icon" />
                  <div class="group-panel-chip-copy">
                    <strong>群精华</strong>
                    <span>{{ selectedEssences.length ? `${selectedEssences.length} 条已收录` : '点击查看群精华' }}</span>
                  </div>
                </button>
              </section>

              <section v-if="activeGroupToolPanel" class="group-tool-card group-panel-stage group-panel-stage-groups" :data-panel="activeGroupToolPanel">
                <template v-if="activeGroupToolPanel === 'notice'">
                  <div class="group-tool-card-title">
                    <ChatDotRound />
                    <strong>群公告</strong>
                  </div>
                  <p>{{ selectedGroup.notice || '暂未设置群公告，进入群会话后可以查看或编辑。' }}</p>
                  <el-button plain @click="openConversation(selectedConversation.id)">去群公告入口</el-button>
                </template>

                <template v-else-if="activeGroupToolPanel === 'checkin'">
                  <div class="group-tool-card-title">
                    <Calendar />
                    <strong>今日签到</strong>
                  </div>
                  <p>
                    {{
                      selectedCheckIn
                        ? (selectedCheckIn.checkedInToday ? `今天已签到，连续 ${selectedCheckIn.streakDays} 天。` : `今天已有 ${selectedCheckIn.todayCount} 人签到。`)
                        : '进入群会话后，可以在顶部直接签到。'
                    }}
                  </p>
                  <el-button plain @click="openConversation(selectedConversation.id)">去签到入口</el-button>
                </template>

                <template v-else-if="activeGroupToolPanel === 'polls'">
                  <div class="group-tool-card-title">
                    <CollectionTag />
                    <strong>群投票</strong>
                  </div>
                  <p>当前已有 {{ selectedPolls.length }} 个投票。进入群会话后，顶部就有“发起投票”按钮。</p>
                  <el-button plain @click="openConversation(selectedConversation.id)">去投票入口</el-button>
                </template>

                <template v-else-if="activeGroupToolPanel === 'essence'">
                  <div class="group-tool-card-title">
                    <CollectionTag />
                    <strong>群精华</strong>
                  </div>
                  <p>{{ selectedEssences.length ? `当前已收录 ${selectedEssences.length} 条精华消息。` : '进入群会话后，可把重点消息收录为群精华。' }}</p>
                  <div v-if="selectedEssences.length" class="essence-list">
                    <article v-for="essence in selectedEssences.slice(0, 3)" :key="essence.messageId" class="essence-card">
                      <header>
                        <strong>{{ essence.sender.nickname }}</strong>
                        <span>{{ formatServerTime(essence.sendTime, 'MM-DD HH:mm') }}</span>
                      </header>
                      <p>{{ essence.contentType === 'TEXT' ? essence.content : `[${essence.contentType}]` }}</p>
                      <footer class="essence-card-footer">
                        <span class="muted">收录者 {{ essence.essenceSetBy.nickname }}</span>
                      </footer>
                    </article>
                  </div>
                  <p v-else class="muted">当前还没有群精华，去群会话里把重点消息收录起来吧。</p>
                  <el-button plain @click="openConversation(selectedConversation.id)">去精华入口</el-button>
                </template>
              </section>

              <section class="group-member-preview">
                <header>
                  <strong>成员预览</strong>
                  <span>{{ selectedMembers.length }} 人</span>
                </header>
                <div class="group-member-grid">
                  <div v-for="member in selectedMembers.slice(0, 8)" :key="member.userId" class="group-member-chip">
                    <div class="group-member-chip-avatar">
                      <img v-if="member.avatarUrl" :src="resolveAssetUrl(member.avatarUrl)" alt="group member avatar" class="avatar-image" />
                      <template v-else>{{ (member.groupNickname || member.nickname).slice(0, 1) }}</template>
                    </div>
                    <div class="group-member-chip-copy">
                      <strong>{{ member.groupNickname || member.nickname }}</strong>
                      <span>{{ member.role }}</span>
                    </div>
                  </div>
                </div>
              </section>
            </div>
          </div>
          <div v-else class="empty-state group-tools-empty">选择左侧任意群聊，就能直接看到群成员、投票和签到入口。</div>
        </div>
      </section>
    </div>
  </AppShell>
</template>
