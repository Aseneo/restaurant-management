// 轻量认证状态模块（最终收尾新增）。
// 只保存“当前登录用户”这一份内存状态，不引入 Pinia（任务清单未授权新依赖）。
//
// 重要规则（docs/前端最终收尾文档第 5 节）：
//   - 当前用户只存内存；浏览器刷新后靠 GET /api/v1/auth/me + 会话 Cookie 恢复；
//   - 密码、会话 ID、CSRF Token 一律不写入 localStorage；
//   - /auth/me 的恢复请求在页面里只允许有一个进行中的 Promise（防止跳转循环）。

import { ref } from 'vue'
import {
  getCsrf,
  getMe,
  login as loginApi,
  logout as logoutApi,
  updateMyPassword as changePasswordApi,
} from '../api/auth'
import { setCsrfToken, setUnauthorizedHandler } from '../api/http'

// 当前登录用户（null 表示未登录）；字段：id、username、displayName、role
const currentUser = ref(null)

// “正在恢复会话”的 Promise；只允许存在一个，多个路由守卫同时触发时共享同一个请求
let mePromise = null

// 标记应用启动时是否已成功取得过 CSRF Token；登录流程据此决定是否需要先获取
let csrfReady = false

/** 拉取并保存 CSRF Token（登录前、登录后、退出后、改密后都要重新获取） */
export async function refreshCsrf() {
  const data = await getCsrf()
  setCsrfToken(data.token, data.headerName)
}

/**
 * 恢复当前登录用户：已有结果直接返回；否则请求 /auth/me（并发时共享同一个 Promise）。
 * 未登录时 /auth/me 返回 401，这里把错误抛给调用方（路由守卫据此跳登录页）。
 */
export function initSession() {
  if (currentUser.value) {
    return Promise.resolve(currentUser.value)
  }
  if (!mePromise) {
    mePromise = getMe()
      .then((user) => {
        currentUser.value = user
        return user
      })
      .finally(() => {
        // 无论成功失败都清掉挂起的 Promise，下次重新发起
        mePromise = null
      })
  }
  return mePromise
}

/**
 * 真实登录：先拿 CSRF Token → 调登录接口（建立会话 Cookie）→
 * 保存用户 → 重新获取一次 CSRF Token（后端会话变更后旧 Token 可能失效）。
 * 任意一步失败都抛错，由登录页展示后端 message；不自动填充密码。
 */
export async function login(username, password) {
  if (!csrfReady) {
    await refreshCsrf()
  }
  const user = await loginApi(username, password)
  currentUser.value = user
  // 登录成功后必须重新获取一次 CSRF Token（合同要求）
  await refreshCsrf()
  return user
}

/**
 * 退出登录：通知后端销毁会话 → 清空本地用户 → 重取 CSRF Token。
 * 即使后端调用失败也保证本地状态被清空（finally）。
 */
export async function logout() {
  try {
    await logoutApi()
  } finally {
    currentUser.value = null
    try {
      await refreshCsrf()
    } catch {
      // 后端不可用时无法刷新 Token，保留旧值即可，下次登录时会重试
    }
  }
}

/**
 * 修改本人密码：成功后旧会话失效，清空本地状态并重取 CSRF Token，
 * 由调用方（顶栏）负责跳回登录页。
 */
export async function changeMyPassword(currentPassword, newPassword) {
  await changePasswordApi(currentPassword, newPassword)
  currentUser.value = null
  try {
    await refreshCsrf()
  } catch {
    // 同上：失败不阻塞“回到登录页”
  }
}

/** 401 统一处理（由 http.js 的 401 回调调用）：清空状态并整页回到登录页 */
function handleUnauthorized() {
  currentUser.value = null
  // 用整页跳转而非 router.push：彻底丢弃所有内存状态（包括页面组件里的旧数据），
  // 也不会形成 session ↔ router 的模块循环依赖；带上当前地址方便登录后跳回
  const current = window.location.pathname + window.location.search
  window.location.assign(`/login?redirect=${encodeURIComponent(current)}`)
}

/** 只读访问当前用户（响应式，顶栏和侧栏用它刷新显示） */
export function getCurrentUser() {
  return currentUser
}

// 模块加载时注册 401 回调，完成 http.js ↔ 认证状态的单向解耦：
// http.js 只负责“通知会话失效”，这里负责清状态，路由守卫负责跳转。
// 同时在应用启动时就匿名获取一次 CSRF Token；后端未启动时页面仍能打开，
// 用户点登录时会再次尝试获取。
setUnauthorizedHandler(handleUnauthorized)
refreshCsrf()
  .then(() => {
    csrfReady = true
  })
  .catch(() => {
    // 失败不阻塞页面；登录流程会重新获取
  })
