// 表单校验规则（最终收尾审查修复新增）：
// 与后端注册/改密校验保持一致（用户名 4-50 位；密码 8-64 位且必须同时包含字母和数字），
// 避免前端放行必然被后端 400 拒绝的数据，也避免错误拒绝合法输入。
// 规则若与后端不一致，以后端合同为准并同步修改这里。

/** 密码复杂度：至少一个字母 + 至少一个数字，总长 8-64 位 */
export const PASSWORD_PATTERN = /^(?=.*[A-Za-z])(?=.*\d).{8,64}$/

/** 新密码字段的通用校验规则（创建账号、重置密码、修改本人密码共用） */
export const newPasswordRules = [
  { required: true, message: '请输入新密码', trigger: 'blur' },
  {
    pattern: PASSWORD_PATTERN,
    message: '密码为 8-64 位，且必须同时包含字母和数字',
    trigger: 'blur',
  },
]

/** 确认新密码字段：必须与新密码一致（一致性校验在页面里写，因为要读到另一个字段值） */
export function confirmPasswordRules(getPassword) {
  return [
    { required: true, message: '请再次输入新密码', trigger: 'blur' },
    {
      validator: (rule, value, callback) => {
        if (value !== getPassword()) {
          callback(new Error('两次输入的新密码不一致'))
        } else {
          callback()
        }
      },
      trigger: 'blur',
    },
  ]
}
