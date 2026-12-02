import api from "../config/axios";
import type { ApiResponse } from "../types/api";
export type Eligibility = { adminApproved?: boolean; matchingRequirementsEnabled?: boolean; eligible: boolean; profileComplete: boolean; identityVerified: boolean; identityStatus: string; selfieVerified: boolean; documentConfirmed: boolean; missingRequirements: string[] };
export type MyIdentity = {
  verification: { userId: string; status: string; reason: string | null; submittedAt: string | null; verifiedAt: string | null; enabled: boolean };
  documentNumber: string | null;
  documentConfirmed: boolean;
  selfieUploaded: boolean;
  selfieVerified: boolean;
  selfieUrl: string | null;
  pendingReplacement: boolean;
  documentFullName: string | null;
  imageRevision: string;
  demoFields?: string[];
  faceUrl: string | null; frontUrl: string | null; backUrl: string | null;
};
export type IdentityProgress = {
  documentFullName?: string | null;
  facePhotoUploaded?: boolean;
  scanPassed: boolean; selfiePassed: boolean; frontPassed: boolean; backPassed: boolean;
  frontReason: string | null; backReason: string | null; status: string; documentNumber: string | null;
  selfieUrl: string | null; frontUrl: string | null; backUrl: string | null; updatedAt: string | null; version: number;
};
export type IdentityOutcome = { status: string; reason: string | null };
export type IdentityProfile = { outcome?: IdentityOutcome; eligibility: Eligibility; personal: MyIdentity; progress: IdentityProgress };
export const identityService = {
  async options(signal?: AbortSignal): Promise<{ facePhotoUploadEnabled: boolean; photoRequiresAdminReview: boolean }> {
    return (await api.get<ApiResponse<{ facePhotoUploadEnabled: boolean; photoRequiresAdminReview: boolean }>>("/identity/progress/options", { signal })).data.result;
  },
  async profile(signal?: AbortSignal): Promise<IdentityProfile> {
    return (await api.get<ApiResponse<IdentityProfile>>("/identity/progress/profile", { signal })).data.result;
  },
  async progress(signal?: AbortSignal): Promise<IdentityProgress> {
    const r = await api.get<ApiResponse<IdentityProgress>>("/identity/progress", { signal });
    return r.data.result;
  },
  async mine(signal?: AbortSignal): Promise<MyIdentity> {
    const r = await api.get<ApiResponse<MyIdentity>>("/identity/me", { signal });
    return r.data.result;
  },
  async eligibility(signal?: AbortSignal): Promise<Eligibility> {
    const r = await api.get<ApiResponse<Eligibility>>("/identity/eligibility", { signal });
    return r.data.result;
  },
};
export function safeNext(value: unknown): string {
  if (typeof value !== "string" || !/^\/(home|discover|jobs|posts|saved|skipped|candidates|matches|messages|notifications|wallet|reports|profile)(\/|\?|#|$)/.test(value) || value.includes("\\")) return "/home";
  return value;
}
export function onboardingUrl(next?: unknown) {
  return `/onboarding?next=${encodeURIComponent(safeNext(next))}`;
}
