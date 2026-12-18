import { createApp } from 'vue'
import { createPinia } from 'pinia'
import App from './App.vue'
import { handleSessionExpiry } from './api/client'
import { createAdminRouter } from './router'
import { useSessionStore } from './stores/session'
import './style.css'
import './edit-fields.css'

const pinia = createPinia()
const router = createAdminRouter(pinia)
const session = useSessionStore(pinia)

handleSessionExpiry((token) => {
  const expired = session.expire(token)
  // An initial navigation already waiting for /admin/info will use its own guard.
  if (expired && router.currentRoute.value.meta.permission) {
    void router.replace({ name: 'login' })
  }
})

createApp(App).use(pinia).use(router).mount('#app')
