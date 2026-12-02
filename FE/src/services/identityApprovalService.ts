export type ApprovalCheck = {
  userId: string; accountName: string; email: string | null; incomplete: boolean; message: string; token: string;
  conflicts: { userId: string; accountName: string; email: string | null; kind: string; similarity: number | null }[];
};
export const hasApprovalWarning = (check: ApprovalCheck) => check.incomplete || check.conflicts.length > 0;
