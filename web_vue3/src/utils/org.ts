/** 机构编码规则：一级 6 位，每级 +2 位，三级，总长不超过 10（6-2-2）。 */

export const ORG_ROOT_CODE_LENGTH = 6;
export const ORG_STEP = 2;
export const ORG_MAX_LEVEL = 3;
export const ORG_MAX_CODE_LENGTH = ORG_ROOT_CODE_LENGTH + ORG_STEP * (ORG_MAX_LEVEL - 1);
export const ORG_CODE_PATTERN = /^\d{6}(\d{2}){0,2}$/;

export interface OrgLike {
  code?: string | null;
  level?: number;
}

/** 前端提交前的编码校验；与后端 OrgCode.validate 保持一致。 */
export function isValidOrgCode(code: string): boolean {
  return ORG_CODE_PATTERN.test(code.trim());
}

/** 优先使用后端返回的 level；列表记录没有 level 时回退到一级编码长度。 */
export function isTopLevelOrg(org: OrgLike): boolean {
  if (org.level != null) {
    return org.level === 1;
  }
  return !!org.code && org.code.trim().length === ORG_ROOT_CODE_LENGTH;
}

/** 机构层级（1-3）；优先使用后端返回的 level，缺失时按编码长度推导。 */
export function orgLevelOf(org: OrgLike): number {
  if (org.level != null) {
    return org.level;
  }
  const code = org.code?.trim();
  if (!code || code.length < ORG_ROOT_CODE_LENGTH) {
    return 0;
  }
  return Math.floor((code.length - ORG_ROOT_CODE_LENGTH) / ORG_STEP) + 1;
}
