import type { MenuNode, ProductRecord } from '@/types';
import { adminHttp, unwrap } from './client';

export function fetchProducts(): Promise<ProductRecord[]> {
  return unwrap<ProductRecord[]>(adminHttp.get('/api/admin/products'));
}

export interface OrgProductRecord {
  id: string;
  orgId: string;
  orgCode?: string | null;
  orgName?: string | null;
  productId: string;
  productCode?: string | null;
  productName?: string | null;
  ssoNavName?: string | null;
  validFrom?: string | null;
  validTo?: string | null;
  ssoNavUrl?: string | null;
  status?: string | null;
  inherited: boolean;
}

export interface OrgProductPage {
  records: OrgProductRecord[];
  total: number;
}

export function fetchOrgProductsPage(params: {
  orgCode?: string;
  name?: string;
  page?: number;
  size?: number;
}): Promise<OrgProductPage> {
  return unwrap<OrgProductPage>(adminHttp.get('/api/admin/org-products', { params }));
}

export function updateOrgProductAssignment(id: string, payload: {
  ssoNavName: string;
  validFrom: string;
  validTo: string;
  ssoNavUrl: string;
  status: string;
}): Promise<void> {
  return unwrap<void>(adminHttp.put(`/api/admin/org-products/${encodeURIComponent(id)}`, payload));
}

export function deleteOrgProductAssignment(id: string): Promise<void> {
  return unwrap<void>(adminHttp.delete(`/api/admin/org-products/${encodeURIComponent(id)}`));
}

export function createProduct(payload: {
  code: string; name: string; description?: string; sort?: string;
}): Promise<ProductRecord> {
  return unwrap<ProductRecord>(adminHttp.post('/api/admin/products', payload));
}

export function updateProduct(
  id: string,
  payload: { name?: string; description?: string; sort?: string; status?: string },
): Promise<ProductRecord> {
  return unwrap<ProductRecord>(adminHttp.put(`/api/admin/products/${id}`, payload));
}

export function deleteProduct(id: string): Promise<void> {
  return unwrap<void>(adminHttp.delete(`/api/admin/products/${id}`));
}

export function fetchProductMenus(id: string): Promise<MenuNode[]> {
  return unwrap<MenuNode[]>(adminHttp.get(`/api/admin/products/${id}/menus`));
}

export function bindProductMenus(id: string, menuIds: string[]): Promise<string[]> {
  return unwrap<string[]>(adminHttp.put(`/api/admin/products/${id}/menus`, { menuIds }));
}

