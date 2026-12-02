package com.handsfree.be.service;
import com.handsfree.be.entity.IdentityVerification;
import com.handsfree.be.repository.IdentityRepository;
import org.springframework.web.multipart.MultipartFile;
import java.util.UUID;
import java.time.Instant;

public interface IdentityService {
    record Status(UUID userId, String status, String reason, Instant submittedAt, Instant verifiedAt, boolean enabled) {}
    record QueueRow(UUID userId, String accountName, String status, String reason, Instant submittedAt, Instant verifiedAt, boolean adminApproved, boolean hasDossier) {}
    record Dossier(Status verification, String fullName, String documentData, Double similarity, Boolean live,
                   String documentNumber, boolean pending, long version, boolean selfiePresent, boolean activeVerified, java.util.List<String> demoFields) {
        public Dossier(Status verification,String fullName,String documentData,Double similarity,Boolean live,String documentNumber,boolean pending,long version,boolean selfiePresent,boolean activeVerified){this(verification,fullName,documentData,similarity,live,documentNumber,pending,version,selfiePresent,activeVerified,java.util.List.of());}
    }
    record MyIdentity(Status verification, String documentNumber, boolean documentConfirmed,
                      boolean selfieUploaded, boolean selfieVerified, String selfieUrl, boolean pendingReplacement,
                      String faceUrl, String frontUrl, String backUrl, String documentFullName, String imageRevision, java.util.List<String> demoFields) {
        public MyIdentity(Status verification,String documentNumber,boolean documentConfirmed,boolean selfieUploaded,boolean selfieVerified,String selfieUrl,boolean pendingReplacement,String faceUrl,String frontUrl,String backUrl,String documentFullName,String imageRevision){this(verification,documentNumber,documentConfirmed,selfieUploaded,selfieVerified,selfieUrl,pendingReplacement,faceUrl,frontUrl,backUrl,documentFullName,imageRevision,java.util.List.of());}
    }
    record DocumentCorrection(String documentNumber, String reason, boolean pending, Long version) {}
    record ScanSubmission(byte[] front, byte[] back, byte[] face, byte[] selfie, String fullName,
                          String documentNumber, String evidence, double similarity, boolean approved, String reason, boolean live) {
        public ScanSubmission(byte[] front, byte[] back, byte[] face, byte[] selfie, String fullName,
                              String documentNumber, String evidence, double similarity, boolean approved, String reason) {
            this(front,back,face,selfie,fullName,documentNumber,evidence,similarity,approved,reason,true);
        }
    }
    record Appeal(UUID id, UUID userId, String status, String note, String reason, Instant createdAt,
                  Instant resolvedAt, UUID claimedBy, Instant claimedAt, String fullName, String documentNumber,
                  Double similarity, String documentData, String accountName, String claimedName) {}
    record AppealRequest(String note) {}
    Appeal requestReview(UUID user, AppealRequest request);
    Appeal latestAppeal(UUID user);
    Appeal appeal(UUID actor, UUID id);
    byte[] appealImage(UUID actor, UUID id, String kind);
    com.handsfree.be.dto.response.PageResponse<Appeal> appeals(UUID actor, int page, String state, String search);
    com.handsfree.be.dto.response.PageResponse<Appeal> appeals(UUID actor, int page, String state, String search, int size);
    Appeal claimAppeal(UUID actor, UUID id, boolean release);
    Appeal resolveAppeal(UUID actor, UUID id, Review request);
    void requireNoOpenAppeal(UUID user);
    Status storeScan(UUID user, ScanSubmission data);
    Appeal submitManualReview(UUID user, ScanSubmission data, String note);
    MyIdentity mine(UUID user);
    byte[] ownSelfie(UUID user);
    byte[] ownImage(UUID user, String kind);
    Dossier correctDocument(UUID actor, UUID user, DocumentCorrection request);
    record Eligibility(boolean eligible, boolean profileComplete, boolean identityVerified,
                       String identityStatus, java.util.List<String> missingRequirements, boolean selfieVerified, boolean documentConfirmed, boolean matchingRequirementsEnabled, boolean adminApproved) {}
    Eligibility eligibility(UUID user);
    record Review(boolean approved, Instant submittedAt, String fullName, String reason, Long version, Boolean transferIdentity, UUID expectedIdentityOwner, Long claimVersion, String warningToken) {
        public Review {
            // Optional legacy field: manual ADMIN decisions never transfer ownership.
            if (transferIdentity == null) transferIdentity = false;
        }
        public Review(boolean approved,Instant submittedAt,String fullName,String reason,Long version,Boolean transferIdentity,UUID expectedIdentityOwner,Long claimVersion){this(approved,submittedAt,fullName,reason,version,transferIdentity,expectedIdentityOwner,claimVersion,null);}
        public Review(boolean approved,Instant submittedAt,String fullName,String reason,Long version){this(approved,submittedAt,fullName,reason,version,false,null,null,null);}
    }
    Status review(UUID actor, UUID user, Review request);
    Status status(UUID user);
    Status summary(IdentityVerification identity);
    Status summary(IdentityRepository.State identity);
    void requireVerified(UUID user);
    Status submit(UUID user, MultipartFile front, MultipartFile back, MultipartFile face, MultipartFile video, boolean consent);
    Dossier dossier(UUID actor, UUID user);
    byte[] adminImage(UUID actor, UUID user, String kind);
    byte[] verifiedFace(UUID user);
    com.handsfree.be.dto.response.PageResponse<QueueRow> list(UUID actor, int page);
    com.handsfree.be.dto.response.PageResponse<QueueRow> list(UUID actor, int page, String search, String state);
    com.handsfree.be.dto.response.PageResponse<QueueRow> list(UUID actor, int page, String search, String state, int size);
    byte[] counterpartFace(UUID actor, UUID match);
}
