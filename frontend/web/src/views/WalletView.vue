<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import AppShell from '../components/AppShell.vue'
import { useShellData } from '../composables/useShellData'
import { api, extractErrorMessage, unwrap } from '../lib/api'
import { formatServerTime } from '../lib/time'
import type { WalletLedger, WalletProfile } from '../types'

const {
  profile,
  refreshShellData,
  requestBadgeCount,
  momentNoticeCount,
  interactionUnreadCount,
  changePresenceStatus,
  logout,
} = useShellData()

const wallet = ref<WalletProfile | null>(null)
const ledgers = ref<WalletLedger[]>([])
const loading = ref(false)

const balanceText = computed(() => formatAmount(wallet.value?.balanceAmount ?? 0))

function formatAmount(amount: number) {
  return (amount / 100).toFixed(2)
}

async function loadWallet() {
  loading.value = true
  try {
    const [profileData, ledgerData] = await Promise.all([
      unwrap<WalletProfile>(api.get('/api/wallet/me')),
      unwrap<WalletLedger[]>(api.get('/api/wallet/ledgers')),
    ])
    wallet.value = profileData
    ledgers.value = ledgerData
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '加载钱包失败。'))
  } finally {
    loading.value = false
  }
}

async function promptAmount(action: 'deposit' | 'withdraw') {
  try {
    const { value } = await ElMessageBox.prompt(`请输入${action === 'deposit' ? '充值' : '提现'}金额（元）`, action === 'deposit' ? '虚拟充值' : '虚拟提现', {
      inputPattern: /^(?:0|[1-9]\d*)(?:\.\d{1,2})?$/,
      inputErrorMessage: '请输入正确金额，最多两位小数。',
    })
    const normalized = Math.round(Number(value) * 100)
    if (!normalized || normalized <= 0) {
      return
    }
    await unwrap(api.post(`/api/wallet/${action}`, { amount: normalized }))
    await loadWallet()
    ElMessage.success(action === 'deposit' ? '充值成功。' : '提现成功。')
  } catch (error) {
    if (error === 'cancel' || error === 'close') {
      return
    }
    ElMessage.error(extractErrorMessage(error, action === 'deposit' ? '充值失败。' : '提现失败。'))
  }
}

onMounted(async () => {
  await loadWallet()
})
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
        <div class="workspace-card" v-loading="loading">
          <div class="workspace-card-header">
            <div>
              <p class="workspace-kicker">钱包</p>
              <h2>虚拟余额</h2>
              <p class="muted">当前余额 {{ balanceText }}</p>
            </div>
            <div class="moments-profile-actions">
              <el-button plain @click="promptAmount('deposit')">充值</el-button>
              <el-button type="primary" @click="promptAmount('withdraw')">提现</el-button>
            </div>
          </div>

          <div class="wallet-balance-card">
            <strong>{{ balanceText }}</strong>
            <span>虚拟金额，单位元</span>
          </div>

          <div class="favorites-list">
            <article v-for="item in ledgers" :key="item.id" class="favorite-card">
              <header class="favorite-card-header">
                <div>
                  <strong>{{ item.remark || item.type }}</strong>
                  <span>{{ item.type }}</span>
                </div>
                <div class="favorite-card-meta">
                  <em>{{ item.direction === 'IN' ? `+${formatAmount(item.amount)}` : `-${formatAmount(item.amount)}` }}</em>
                  <span>{{ formatServerTime(item.createdAt, 'YYYY-MM-DD HH:mm:ss') }}</span>
                </div>
              </header>
              <p class="favorite-text">余额变更后：{{ formatAmount(item.balanceAfter) }}</p>
            </article>
            <el-empty v-if="!ledgers.length" description="还没有账单记录。" />
          </div>
        </div>
      </section>
    </div>
  </AppShell>
</template>
