import { useCallback, useEffect, useState } from "react";
import api from "../../../config/axios";
import type { ApiResponse } from "../../../types/api";
import { getApiErrorMessage } from "../../auth/utils/apiError";
import { hasApprovalWarning, type ApprovalCheck } from "../../../services/identityApprovalService";
export function useIdentityApprovalCheck(userId?: string, revision?: number) {
  const [check, setCheck] = useState<ApprovalCheck | null>(null);
  const [acknowledged, setAcknowledged] = useState(false), [loading, setLoading] = useState(false), [error, setError] = useState("");
  const [refresh, setRefresh] = useState(0), [loadedKey, setLoadedKey] = useState("");
  const requestKey = `${userId || ""}:${revision ?? ""}:${refresh}`;
  const reload = useCallback(() => { setAcknowledged(false); setCheck(null); setLoading(true); setRefresh(v => v + 1); }, []);
  useEffect(() => {
    if (!userId) return;
    const controller = new AbortController();
    void Promise.resolve().then(async () => {
      if (controller.signal.aborted) return;
      setCheck(null); setAcknowledged(false); setLoading(true); setError("");
      try {
        const response = await api.get<ApiResponse<ApprovalCheck>>(`/admin/identities/${userId}/approval-check`, { signal: controller.signal });
        if (!controller.signal.aborted) { setCheck(response.data.result); setLoadedKey(requestKey); }
      } catch (e) { if (!controller.signal.aborted) setError(getApiErrorMessage(e, "Không kiểm tra được trùng danh tính. Vui lòng thử lại trước khi duyệt.")); }
      finally { if (!controller.signal.aborted) setLoading(false); }
    });
    return () => controller.abort();
  }, [userId, requestKey]);
  const current = loadedKey === requestKey ? check : null;
  return { check: current, loading: loading || !!userId && loadedKey !== requestKey && !error, error, acknowledged, setAcknowledged, reload,
    canApprove: !!userId && !!current && current.userId === userId && !loading && !error && (!hasApprovalWarning(current) || acknowledged) };
}
