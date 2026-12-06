const STORAGE_KEY = 'metainsure:last-order'

// 当前标签页只记住最近的订单号，姓名、身份证、卡号与协议号均不进入浏览器存储。
export function loadLastOrderNo() {
  try {
    return sessionStorage.getItem(STORAGE_KEY) || ''
  } catch {
    return ''
  }
}

export function rememberOrderNo(no: string) {
  try {
    sessionStorage.setItem(STORAGE_KEY, no)
  } catch {
    /* 关闭存储时仍可手动查单。 */
  }
}
