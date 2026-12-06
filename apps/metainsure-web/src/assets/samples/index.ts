import medicalSample from './prod_med_std_001.json'
import accidentSample from './prod_acc_spc_002.json'
import type { Config, Product } from '../../types/domain'

export const samples: Config[] = [medicalSample, accidentSample]

const STORAGE_KEY = 'insure-factory:products'

// 服务端按编码查询，目录合并内置样本与当前浏览器打开过的产品。
export function loadProducts(): Product[] {
  let saved: Product[] = []
  try {
    const value: unknown = JSON.parse(localStorage.getItem(STORAGE_KEY) || '[]')
    if (Array.isArray(value)) {
      saved = value.filter(p => p && typeof p.productCode === 'string' && typeof p.productName === 'string')
    }
  } catch {
    /* 缓存损坏或浏览器禁用存储时仍展示内置样本。 */
  }
  const all = new Map<string, Product>()
  for (const p of [...samples, ...saved]) {
    all.set(p.productCode, { productCode: p.productCode, productName: p.productName })
  }
  return [...all.values()]
}

export function saveProducts(products: Product[]) {
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(products))
  } catch {
    /* 存储不可写时继续使用内存目录。 */
  }
}
