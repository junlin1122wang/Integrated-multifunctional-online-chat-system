import { createRouter, createWebHistory } from 'vue-router'
import { readToken } from './lib/api'
import ChatView from './views/ChatView.vue'
import ContactsView from './views/ContactsView.vue'
import FavoritesView from './views/FavoritesView.vue'
import GroupsView from './views/GroupsView.vue'
import InteractionView from './views/InteractionView.vue'
import LoginView from './views/LoginView.vue'
import MomentsView from './views/MomentsView.vue'
import RequestsView from './views/RequestsView.vue'
import RegisterView from './views/RegisterView.vue'
import WalletView from './views/WalletView.vue'

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    { path: '/', redirect: '/chat' },
    { path: '/login', component: LoginView },
    { path: '/register', component: RegisterView },
    { path: '/chat', component: ChatView, meta: { requiresAuth: true } },
    { path: '/contacts', component: ContactsView, meta: { requiresAuth: true } },
    { path: '/groups', component: GroupsView, meta: { requiresAuth: true } },
    { path: '/requests', component: RequestsView, meta: { requiresAuth: true } },
    { path: '/interactions', component: InteractionView, meta: { requiresAuth: true } },
    { path: '/moments', component: MomentsView, meta: { requiresAuth: true } },
    { path: '/favorites', component: FavoritesView, meta: { requiresAuth: true } },
    { path: '/wallet', component: WalletView, meta: { requiresAuth: true } },
  ],
})

router.beforeEach((to) => {
  const token = readToken()
  if (to.meta.requiresAuth && !token) {
    return '/login'
  }
  if ((to.path === '/login' || to.path === '/register') && token) {
    return '/chat'
  }
  return true
})

export default router
