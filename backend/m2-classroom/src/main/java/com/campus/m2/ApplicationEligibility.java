package com.campus.m2;

/** M2-001：角色与授权范围必须来自同一条 RBAC 授权记录。 */
public final class ApplicationEligibility {
    private ApplicationEligibility() {
    }

    public static boolean allows(Long departmentId, String roleCode, String scopeType, Long scopeRefId) {
        if (departmentId == null || departmentId <= 0 || !"TEACHER".equals(roleCode)) {
            return false;
        }
        return ("GLOBAL".equals(scopeType) && scopeRefId == null)
                || ("DEPARTMENT".equals(scopeType) && departmentId.equals(scopeRefId));
    }
}
