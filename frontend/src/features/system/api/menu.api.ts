import { adminAuthGet, get } from '../../../shared/api/request'
import type { MenuNode } from '../../admin/api/admin.types'

export function fetchMyMenus(scope: 'USER' | 'ADMIN' = 'USER'): Promise<MenuNode[]> {
  return get<MenuNode[]>('/menus/my', { params: { scope } })
}

export function fetchCurrentAdminMenus(): Promise<MenuNode[]> {
  return adminAuthGet<MenuNode[]>('/menus/my', { params: { scope: 'ADMIN' } })
}
