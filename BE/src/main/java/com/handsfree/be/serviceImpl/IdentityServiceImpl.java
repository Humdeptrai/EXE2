package com.handsfree.be.serviceImpl;
import static com.handsfree.be.diagnostics.PerformanceTrace.measure;

import com.handsfree.be.service.ManagementService;
import com.handsfree.be.entity.IdentityVerification;
import com.handsfree.be.entity.IdentitySubmission;
import com.handsfree.be.repository.*;
import com.handsfree.be.properties.IdentityProperties;
import com.handsfree.be.exception.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import javax.imageio.ImageIO;
import java.io.*;
import java.time.Instant;
import java.util.*;

@Service @RequiredArgsConstructor
public class IdentityServiceImpl implements com.handsfree.be.service.IdentityService {
    private final IdentityRepository identities;
    private final PlatformSettingsRepository matchingSettings;
    private final com.handsfree.be.service.IdentityRegistryService registry;
    private final IdentitySubmissionRepository submissions;
    private final IdentityAppealRepository appeals;
    private final com.handsfree.be.service.NotificationService notifications;
    private static final List<String> OPEN_APPEALS = List.of("REQUESTED", "PROCESSING");
    private final UserRepository users;
    private final AccountAccess access;
    private final IdentityProperties properties;
    private final IdentityCrypto crypto;
    private final FptIdentityClient provider;
    private final TransactionTemplate transactions;
    private final JobMatchRepository matches;
    private final ContactAccess contacts;
    private final ManagementService management;
    private final IdentityFeedbackService feedback;
    private final IdentityProgressRepository progress;
    private final com.handsfree.be.service.IdentityApprovalCheckService approvalChecks;
    private final com.handsfree.be.service.IdentityDemoService demo;


    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public Eligibility eligibility(UUID user) {
        var account = measure("identity.account", () -> access.active(user));
        List<String> missing = new ArrayList<>();
        if (!org.springframework.util.StringUtils.hasText(account.getFullName())) missing.add("Họ tên");
        if (account.getPhone() == null || !account.getPhone().trim().matches("0[0-9]{9}")) missing.add("Số điện thoại hợp lệ");
        if (!org.springframework.util.StringUtils.hasText(account.getLocation())) missing.add("Nơi ở / khu vực");
        boolean profileComplete = missing.isEmpty();
        var record = measure("identity.state.read", () -> identities.findStateByUserId(user));
        String state = record.map(IdentityRepository.State::getStatus).orElse("NOT_SUBMITTED");
        boolean verified = "VERIFIED".equals(state);
        boolean selfie = verified && record.map(IdentityRepository.State::getSelfieVerifiedAt).isPresent();
        boolean document = verified && record.map(IdentityRepository.State::getDocumentNumberConfirmedAt).isPresent();
        boolean adminApproved = account.isIdentityAdminApproved();
        if (!verified && !adminApproved) missing.add("Xác minh khuôn mặt và CCCD");
        if (!selfie && !adminApproved) missing.add("Selfie trực tiếp đã xác minh");
        if (!document && !adminApproved) missing.add("Số CCCD đã xác nhận");
        boolean required = matchingSettings.findById(1)
                .map(com.handsfree.be.entity.PlatformSettings::isMatchingRequirementsEnabled).orElse(true);
        return new Eligibility(!required || (profileComplete && (adminApproved || verified && selfie && document)), profileComplete, verified || adminApproved,
                adminApproved ? "VERIFIED" : state, List.copyOf(missing), selfie, document, required, adminApproved);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional
    public Status storeScan(UUID user, ScanSubmission data) {
        return storeSubmission(user, data, false);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional
    public Appeal submitManualReview(UUID user, ScanSubmission data, String note) {
        storeSubmission(user, data, true);
        return requestReview(user, new AppealRequest(note));
    }

    private Status storeSubmission(UUID user, ScanSubmission data, boolean manual) {
        registry.lock();
        var account = users.lockById(user).orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        if (!account.isActive()) throw new AppException(ErrorCode.USER_DISABLED);
        requireNoOpenAppeal(user);
        if (data.selfie() == null || data.selfie().length == 0 || (!manual && !validNumber(data.documentNumber())))
            throw new AppException(ErrorCode.IDENTITY_GATEWAY_ERROR);
        var active = identities.findById(user).orElseGet(() -> { var n = new IdentityVerification(); n.setUserId(user); return n; });
        if ("PROCESSING".equals(active.getStatus()) && active.getSubmittedAt() != null
                && active.getSubmittedAt().isAfter(Instant.now().minusSeconds(300))) throw new AppException(ErrorCode.IDENTITY_BUSY);
        var draft = submissions.findById(user).orElseGet(() -> { var n = new IdentitySubmission(); n.setUserId(user); return n; });
        Instant now = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        draft.setStatus(!manual && data.similarity()<.30 ? "REJECTED" : "REVIEW_REQUIRED"); draft.setReason(data.reason()); draft.setSubmittedAt(now); draft.setConsentAt(now);
        draft.setFullName(crypto.encrypt(data.fullName())); draft.setDocumentNumber(crypto.encrypt(data.documentNumber()));
        draft.setDocumentData(crypto.encrypt(data.evidence())); draft.setFrontImage(crypto.encrypt(data.front()));
        draft.setBackImage(crypto.encrypt(data.back())); draft.setFaceImage(crypto.encrypt(data.face()));
        draft.setSelfieImage(crypto.encrypt(data.selfie())); draft.setSelfieVerifiedAt(now);
        draft.setDocumentNumberConfirmedAt(null); draft.setSimilarity(data.similarity()); draft.setLive(data.live());
        boolean autoApproval = !manual && data.approved() && data.live();
        var assessment=autoApproval?registry.assess(user,data.documentNumber(),data.evidence()):new com.handsfree.be.service.IdentityRegistryService.Assessment(false,"",List.of());
        if(autoApproval && !assessment.allowed()) {draft.setStatus("REVIEW_REQUIRED");draft.setReason(assessment.message());}
        if (autoApproval && assessment.allowed()) {
            registry.claim(user,data.documentNumber(),data.evidence(),false,false);
            publish(active, draft, data.fullName(), data.reason());
            identities.saveAndFlush(active);
            if (submissions.existsById(user)) submissions.deleteById(user);
        } else {
            submissions.saveAndFlush(draft);
            if (!"VERIFIED".equals(active.getStatus())) {
                active.setStatus(draft.getStatus()); active.setSubmittedAt(now); active.setReason(draft.getReason());
                active.setVerifiedAt(null); active.setSelfieVerifiedAt(null); active.setDocumentNumberConfirmedAt(null);
                identities.saveAndFlush(active);
            }
        }
        var outcome=autoApproval && assessment.allowed() ? summary(active) : draftStatus(draft);
        feedback.send(user,outcome.status(),outcome.reason(),false);
        return outcome;
    }

    private void publish(IdentityVerification active, IdentitySubmission draft, String name, String reason) {
        active.setStatus("VERIFIED"); active.setReason(reason); active.setSubmittedAt(draft.getSubmittedAt());
        active.setVerifiedAt(Instant.now()); active.setConsentAt(draft.getConsentAt());
        active.setFullName(crypto.encrypt(name)); active.setDocumentData(draft.getDocumentData());
        active.setFrontImage(draft.getFrontImage()); active.setBackImage(draft.getBackImage()); active.setFaceImage(draft.getFaceImage());
        active.setSelfieImage(draft.getSelfieImage()); active.setSelfieVerifiedAt(Instant.now());
        active.setDocumentNumber(draft.getDocumentNumber()); active.setDocumentNumberConfirmedAt(Instant.now());
        active.setSimilarity(draft.getSimilarity()); active.setLive(draft.getLive());
    }

    private boolean validNumber(String value) { return value != null && value.matches("[0-9]{12}"); }

    @Override
    @org.springframework.transaction.annotation.Transactional
    public Status review(UUID actor, UUID user, Review request) {
        registry.lock();
        access.operator(actor, true);
        users.lockById(user).orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        var active = get(user);
        var openAppeal = appeals.findFirstByUserIdAndStatusIn(user, OPEN_APPEALS).orElse(null);
        claimForManualAction(actor, openAppeal);
        var draft = submissions.lockById(user).orElseThrow(() -> new AppException(ErrorCode.IDENTITY_REVIEW_CONFLICT));
        if (request == null || request.submittedAt() == null || request.version() == null)
            throw new AppException(ErrorCode.VALIDATION_FAILED);
        if ((!"REVIEW_REQUIRED".equals(draft.getStatus()) && !"REJECTED".equals(draft.getStatus())) || !request.submittedAt().equals(draft.getSubmittedAt()) || request.version() != draft.getVersion())
            throw new AppException(ErrorCode.IDENTITY_REVIEW_CONFLICT);
        String name = request.fullName() == null ? "" : request.fullName().trim();
        String reason = request.reason() == null ? "" : request.reason().trim();
        if (reason.isEmpty() || reason.length() > 500 || (request.approved() && (name.length() < 2 || name.length() > 100))
                || (!request.approved() && reason.isEmpty())) throw new AppException(ErrorCode.VALIDATION_FAILED);
        if (request.approved()) {
            // ADMIN is the final decision maker. Automated face/OCR/duplicate
            // findings are advisory and never revoke another account on approval.
            if (draft.getSelfieImage() == null || draft.getFaceImage() == null
                    || draft.getFrontImage() == null || draft.getBackImage() == null)
                throw new AppException(ErrorCode.IDENTITY_REVIEW_CONFLICT);
            approvalChecks.requireAcknowledged(actor,user,request.warningToken());
            management.log(actor,"IDENTITY_MANUAL_APPROVAL",user+" | Cảnh báo danh tính đã được kiểm tra; tài khoản cũ được giữ nguyên | "+reason);
            publish(active, draft, name, "ADMIN đã duyệt: " + reason.substring(0, Math.min(reason.length(),480)));
            identities.saveAndFlush(active); submissions.delete(draft);
        } else {
            draft.setStatus("REJECTED"); draft.setReason(reason);
            if (!"VERIFIED".equals(active.getStatus())) {
                active.setStatus("REJECTED"); active.setReason(reason); identities.saveAndFlush(active);
            }
            submissions.saveAndFlush(draft);
        }
        if (openAppeal != null) {
            openAppeal.setStatus(request.approved() ? "RESOLVED" : "REJECTED");
            openAppeal.setReason(reason); openAppeal.setResolvedAt(Instant.now()); appeals.saveAndFlush(openAppeal);

        }
        progress.lockById(user).ifPresent(p -> {
            p.setStatus(request.approved()?"VERIFIED":"REJECTED"); p.setOutcomeReason(reason);
            p.setUpdatedAt(Instant.now()); progress.save(p);
        });
        feedback.send(user,request.approved()?"VERIFIED":"REJECTED",reason,true);
        if (!request.approved()) management.log(actor, "IDENTITY_REJECT", user + " | " + reason);
        return summary(active);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public MyIdentity mine(UUID user) {
        var account = measure("identity.account", () -> access.active(user));
        var active = measure("identity.active.read", () -> identities.findReadModel(user).orElse(null));
        var draft = measure("identity.submission.read", () -> submissions.findReadModel(user).orElse(null));
        boolean useActive = active != null && "VERIFIED".equals(active.getStatus())
                && active.getHasSelfie() && active.getDocumentNumberConfirmedAt() != null;
        boolean replacement = draft != null && active != null && "VERIFIED".equals(active.getStatus());
        var selected = !useActive && draft != null ? draft : active;
        if (selected == null) return completeDemo(new MyIdentity(effectiveStatus(account.isIdentityAdminApproved(), new Status(user, "NOT_SUBMITTED", null, account.getCreatedAt(), null, properties.isEnabled())),
                null, false, false, false, null, false, null, null, null, null, "none"),account);
        boolean pending = selected == draft;
        var status = new Status(user, selected.getStatus(), selected.getReason(), selected.getSubmittedAt(),
                pending ? null : selected.getVerifiedAt(), properties.isEnabled());
        return completeDemo(new MyIdentity(effectiveStatus(account.isIdentityAdminApproved(),status), crypto.text(selected.getDocumentNumber()),
                !pending && useActive && selected.getDocumentNumberConfirmedAt() != null,
                selected.getHasSelfie(), !pending && useActive && selected.getSelfieVerifiedAt() != null,
                selected.getHasSelfie() ? "/identity/me/selfie" : null, replacement,
                selected.getHasFace() ? "/identity/me/images/face" : null,
                selected.getHasFront() ? "/identity/me/images/front" : null,
                selected.getHasBack() ? "/identity/me/images/back" : null, crypto.text(selected.getFullName()),
                (pending ? "draft-" : "active-") + selected.getVersion()),account);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public byte[] ownSelfie(UUID user) { return ownImage(user, "selfie"); }

    private boolean present(String value) { return value != null && !value.isBlank(); }
    private boolean progressImage(IdentityProgressRepository.Snapshot p,String kind) {
        if(p==null)return false;
        return switch(kind){case "face"->p.getHasFace();case "selfie"->p.getHasSelfie();case "front"->p.getHasFront();case "back"->p.getHasBack();default->false;};
    }
    private MyIdentity completeDemo(MyIdentity raw,com.handsfree.be.entity.User account) {
        if(!"VERIFIED".equals(raw.verification().status()))return raw;
        var sample=demo.profile(account.getId(),account.getFullName());
        var p=progress.findSnapshot(account.getId()).orElse(null);var fields=new ArrayList<String>();
        String[] kinds={"face","selfie","front","back"},urls={raw.faceUrl(),raw.selfieUrl(),raw.frontUrl(),raw.backUrl()};
        for(int n=0;n<kinds.length;n++)if(!present(urls[n])){
            if(progressImage(p,kinds[n]))urls[n]="/identity/progress/images/"+kinds[n];
            else{urls[n]="/identity/me/images/"+kinds[n];fields.add(kinds[n]);}
        }
        String name=raw.documentFullName(),number=raw.documentNumber();
        if(!present(name)){name=sample.fullName();fields.add("fullName");}
        if(!present(number)&&p!=null)number=crypto.text(p.getDocumentNumber());
        if(!present(number)){number=sample.documentNumber();fields.add("documentNumber");}
        return new MyIdentity(raw.verification(),number,raw.documentConfirmed(),raw.selfieUploaded(),raw.selfieVerified(),urls[1],raw.pendingReplacement(),
                urls[0],urls[2],urls[3],name,raw.imageRevision()+"-"+sample.revision(),List.copyOf(fields));
    }
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public byte[] ownImage(UUID user, String kind) {
        var account=measure("identity.account", () -> access.active(user));
        if (!Set.of("face", "front", "back", "selfie").contains(kind)) throw new AppException(ErrorCode.VALIDATION_FAILED);
        var active = measure("identity.active.read", () -> identities.findReadModel(user).orElse(null));
        boolean useActive = active != null && "VERIFIED".equals(active.getStatus())
                && active.getHasSelfie() && active.getDocumentNumberConfirmedAt() != null;
        var data = measure("identity.image.read", () -> {
            if (!useActive && submissions.existsById(user)) return submissions.findImageData(user, kind);
            return identities.findImageData(user, kind);
        }).map(IdentityImageData::getData).orElse(null);
        if(data!=null)return crypto.decrypt(data);
        if(account.isIdentityAdminApproved()||active!=null&&"VERIFIED".equals(active.getStatus())){
            var saved=progress.findImageData(user,kind).map(IdentityImageData::getData).orElse(null);
            return saved!=null?crypto.decrypt(saved):demo.image(user,account.getFullName(),kind);
        }
        throw new AppException(ErrorCode.IDENTITY_NOT_FOUND);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional
    public Dossier correctDocument(UUID actor, UUID user, DocumentCorrection request) {
        registry.lock();
        access.operator(actor, true);
        if (request == null || !validNumber(request.documentNumber()) || request.version() == null
                || request.reason() == null || request.reason().isBlank() || request.reason().length() > 300)
            throw new AppException(ErrorCode.VALIDATION_FAILED);
        users.lockById(user).orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        var openAppeal = appeals.findFirstByUserIdAndStatusIn(user, OPEN_APPEALS).orElse(null);
        claimForManualAction(actor, openAppeal);
        var draft = submissions.lockById(user).orElse(null);
        String previous;
        if (request.pending()) {
            if (draft == null || draft.getVersion() != request.version()) throw new AppException(ErrorCode.IDENTITY_REVIEW_CONFLICT);
            previous = crypto.text(draft.getDocumentNumber()); draft.setDocumentNumber(crypto.encrypt(request.documentNumber()));
            submissions.saveAndFlush(draft);
        } else {
            if (draft != null) throw new AppException(ErrorCode.IDENTITY_REVIEW_CONFLICT);
            var active = get(user);
            if (active.getVersion() != request.version() || !"VERIFIED".equals(active.getStatus()))
                throw new AppException(ErrorCode.IDENTITY_REVIEW_CONFLICT);
            registry.claim(user,request.documentNumber(),crypto.text(active.getDocumentData()),true,false);
            previous = crypto.text(active.getDocumentNumber()); active.setDocumentNumber(crypto.encrypt(request.documentNumber()));
            active.setDocumentNumberConfirmedAt(Instant.now()); identities.saveAndFlush(active);
        }
        management.log(actor, "IDENTITY_DOCUMENT_CORRECTION", user + " " + mask(previous) + " -> "
                + mask(request.documentNumber()) + " | " + request.reason().trim());
        return dossier(actor, user);
    }
    private String mask(String value) { return value == null || value.length() < 4 ? "none" : "********" + value.substring(value.length()-4); }
    private Status draftStatus(IdentitySubmission draft) {
        return new Status(draft.getUserId(), draft.getStatus(), draft.getReason(), draft.getSubmittedAt(), null, properties.isEnabled());
    }

    public Status status(UUID user) {
        var account = access.active(user);
        return effectiveStatus(account.isIdentityAdminApproved(),identities.findStateByUserId(user).map(this::summary)
                .orElse(new Status(user, "NOT_SUBMITTED", null, null, null, properties.isEnabled())));
    }
    private Status effectiveStatus(boolean adminApproved,Status raw) {
        return adminApproved ? new Status(raw.userId(),"VERIFIED","ADMIN đã duyệt xác thực tài khoản.",raw.submittedAt(),raw.verifiedAt(),raw.enabled()) : raw;
    }
    public Status summary(IdentityVerification i) {
        return new Status(i.getUserId(), i.getStatus(), i.getReason(), i.getSubmittedAt(), i.getVerifiedAt(), properties.isEnabled());
    }
    public Status summary(IdentityRepository.State i) {
        return new Status(i.getUserId(), i.getStatus(), i.getReason(), i.getSubmittedAt(), i.getVerifiedAt(), properties.isEnabled());
    }
    public void requireVerified(UUID user) {
        var eligibility = eligibility(user);
        if (!eligibility.matchingRequirementsEnabled()) return;
        if (eligibility.adminApproved()) { if (!eligibility.profileComplete()) throw new AppException(ErrorCode.PROFILE_REQUIRED); return; }
        if (!eligibility.identityVerified() || !eligibility.selfieVerified() || !eligibility.documentConfirmed()) throw new AppException(ErrorCode.IDENTITY_REQUIRED);
        if (!eligibility.profileComplete()) throw new AppException(ErrorCode.PROFILE_REQUIRED);
    }
    public Status submit(UUID user, MultipartFile front, MultipartFile back, MultipartFile face, MultipartFile video, boolean consent) {
        access.active(user);
        requireNoOpenAppeal(user);
        if (!consent) throw new AppException(ErrorCode.VALIDATION_FAILED);
        if (!properties.isEnabled() || properties.getApiKey().isBlank()) throw new AppException(ErrorCode.IDENTITY_NOT_CONFIGURED);
        crypto.validateKey();
        byte[] f = jpeg(front), b = jpeg(back), s = jpeg(face), v = video(video);
        Instant attempt = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        Status existing = transactions.execute(tx -> {
            users.lockById(user).orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
            requireNoOpenAppeal(user);
            var i = identities.findById(user).orElseGet(() -> { var n = new IdentityVerification(); n.setUserId(user); return n; });
            if ("VERIFIED".equals(i.getStatus())) return summary(i);
            if (i.getSubmittedAt() != null && i.getSubmittedAt().isAfter(attempt.minusSeconds("PROCESSING".equals(i.getStatus()) ? 300 : 60)))
                throw new AppException(ErrorCode.IDENTITY_BUSY);
            if (submissions.existsById(user)) submissions.deleteById(user);
            i.setSelfieImage(null); i.setSelfieVerifiedAt(null); i.setDocumentNumber(null); i.setDocumentNumberConfirmedAt(null);
            i.setStatus("PROCESSING"); i.setSubmittedAt(attempt); i.setConsentAt(attempt); i.setReason("Đang đối chiếu hồ sơ");
            i.setFullName(null); i.setDocumentData(null); i.setSimilarity(null); i.setLive(null); i.setVerifiedAt(null);
            i.setFrontImage(crypto.encrypt(f)); i.setBackImage(crypto.encrypt(b)); i.setFaceImage(crypto.encrypt(s));
            identities.saveAndFlush(i); return null;
        });
        if (existing != null) return existing;
        FptIdentityClient.Result result;
        try { result = provider.verify(f, b, s, v); }
        catch (Exception e) {
            transactions.executeWithoutResult(tx -> identities.lockById(user).ifPresent(i -> {
                if (attempt.equals(i.getSubmittedAt())) { i.setStatus("ERROR"); i.setReason("Dịch vụ xác thực chưa sẵn sàng. Vui lòng gửi lại sau."); feedback.send(user,"ERROR",i.getReason(),false); }
            }));
            throw e;
        }
        return transactions.execute(tx -> {
            var i = identities.lockById(user).orElseThrow(() -> new AppException(ErrorCode.IDENTITY_NOT_FOUND));
            if (!attempt.equals(i.getSubmittedAt())) throw new AppException(ErrorCode.IDENTITY_BUSY);
            i.setStatus(result.verified() ? "VERIFIED" : "REJECTED"); i.setReason(result.reason());
            i.setVerifiedAt(result.verified() ? Instant.now() : null);
            i.setFullName(crypto.encrypt(result.name())); i.setDocumentData(crypto.encrypt(result.document()));
            i.setSimilarity(result.similarity()); i.setLive(result.live());
            feedback.send(user,i.getStatus(),i.getReason(),false);
            return summary(i);
        });
    }
    @org.springframework.transaction.annotation.Transactional(readOnly=true)
    public Dossier dossier(UUID actor, UUID user) {
        access.operator(actor, true);
        var account=users.findById(user).orElseThrow(()->new AppException(ErrorCode.USER_NOT_FOUND));
        var i=identities.findById(user).orElse(null);var draft=submissions.findById(user).orElse(null);
        management.log(actor, "IDENTITY_VIEW", user.toString());
        Dossier raw;
        if(draft!=null)raw=new Dossier(draftStatus(draft),crypto.text(draft.getFullName()),crypto.text(draft.getDocumentData()),draft.getSimilarity(),draft.getLive(),
                crypto.text(draft.getDocumentNumber()),true,draft.getVersion(),draft.getSelfieImage()!=null,i!=null&&"VERIFIED".equals(i.getStatus()));
        else if(i!=null)raw=new Dossier(effectiveStatus(account.isIdentityAdminApproved(),summary(i)),crypto.text(i.getFullName()),crypto.text(i.getDocumentData()),i.getSimilarity(),i.getLive(),
                crypto.text(i.getDocumentNumber()),false,i.getVersion(),i.getSelfieImage()!=null,"VERIFIED".equals(i.getStatus()));
        else if(account.isIdentityAdminApproved())raw=new Dossier(effectiveStatus(true,new Status(user,"NOT_SUBMITTED",null,account.getCreatedAt(),null,properties.isEnabled())),null,null,null,null,null,false,0,false,false);
        else throw new AppException(ErrorCode.IDENTITY_NOT_FOUND);
        if(!account.isIdentityAdminApproved()&&!raw.activeVerified())return raw;
        var sample=demo.profile(user,account.getFullName());var fields=new ArrayList<String>();
        var p=progress.findSnapshot(user).orElse(null);
        for(String kind:List.of("face","selfie","front","back")){
            boolean has=draft!=null?switch(kind){case "face"->draft.getFaceImage()!=null;case "selfie"->draft.getSelfieImage()!=null;case "front"->draft.getFrontImage()!=null;default->draft.getBackImage()!=null;}
                    :i!=null&&switch(kind){case "face"->i.getFaceImage()!=null;case "selfie"->i.getSelfieImage()!=null;case "front"->i.getFrontImage()!=null;default->i.getBackImage()!=null;};
            if(!has&&!progressImage(p,kind))fields.add(kind);
        }
        String name=raw.fullName(),number=raw.documentNumber();
        if(!present(name)){name=sample.fullName();fields.add("fullName");}
        if(!present(number)&&p!=null)number=crypto.text(p.getDocumentNumber());
        if(!present(number)){number=sample.documentNumber();fields.add("documentNumber");}
        return new Dossier(raw.verification(),name,raw.documentData(),raw.similarity(),raw.live(),number,raw.pending(),raw.version(),raw.selfiePresent(),raw.activeVerified(),List.copyOf(fields));
    }
    @org.springframework.transaction.annotation.Transactional(readOnly=true)
    public byte[] adminImage(UUID actor, UUID user, String kind) {
        access.operator(actor, true);
        if(!Set.of("front","back","face","selfie").contains(kind))throw new AppException(ErrorCode.FORBIDDEN);
        var account=users.findById(user).orElseThrow(()->new AppException(ErrorCode.USER_NOT_FOUND));
        var data=(submissions.existsById(user)?submissions.findImageData(user,kind):identities.findImageData(user,kind)).map(IdentityImageData::getData).orElse(null);
        if(data==null&&(account.isIdentityAdminApproved()||identities.existsByUserIdAndStatus(user,"VERIFIED"))){
            data=progress.findImageData(user,kind).map(IdentityImageData::getData).orElse(null);
            if(data==null)return demo.image(user,account.getFullName(),kind);
        }
        if(data==null)throw new AppException(ErrorCode.IDENTITY_NOT_FOUND);
        management.log(actor, "IDENTITY_IMAGE_VIEW", user + " " + kind);
        return crypto.decrypt(data);
    }
    public byte[] verifiedFace(UUID user) {
        var i = get(user);
        if (!"VERIFIED".equals(i.getStatus()) || i.getSelfieImage() == null || i.getSelfieVerifiedAt() == null) throw new AppException(ErrorCode.IDENTITY_NOT_FOUND);
        return crypto.decrypt(i.getSelfieImage());
    }
    @Override @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public com.handsfree.be.dto.response.PageResponse<QueueRow> list(UUID actor, int page) {
        return list(actor,page,"","");
    }
    @Override @org.springframework.transaction.annotation.Transactional(readOnly=true)
    public com.handsfree.be.dto.response.PageResponse<QueueRow> list(UUID actor,int page,String search,String state) {
        return list(actor,page,search,state,10);
    }
    @Override @org.springframework.transaction.annotation.Transactional(readOnly=true)
    public com.handsfree.be.dto.response.PageResponse<QueueRow> list(UUID actor,int page,String search,String state,int size) {
        OperatorPageSize.require(size);
        access.operator(actor, false);
        if(search==null || search.length()>100 || !Set.of("","NOT_SUBMITTED","PROCESSING","REVIEW_REQUIRED","VERIFIED","REJECTED","ERROR").contains(state)) throw new AppException(ErrorCode.VALIDATION_FAILED);
        String q=search.trim().toLowerCase(Locale.ROOT);
        if(!q.isEmpty()) q="%"+q.replace("!","!!").replace("%","!%").replace("_","!_")+"%";
        var queue = identities.searchQueue(state,q,org.springframework.data.domain.PageRequest.of(Math.max(page, 0), size));
        return com.handsfree.be.dto.response.PageResponse.from(queue.map(i -> new QueueRow(i.getUserId(),i.getAccountName(),i.getStatus(),i.getReason(),i.getSubmittedAt(),i.getVerifiedAt(),i.getAdminApproved(),i.getHasDossier())));
    }
    @Override @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public byte[] counterpartFace(UUID actor, UUID match) {
        access.active(actor);
        var m = matches.findById(match).orElseThrow(() -> new AppException(ErrorCode.MATCH_NOT_FOUND));
        if (!m.getConsumer().getId().equals(actor) && !m.getProvider().getId().equals(actor)) throw new AppException(ErrorCode.MATCH_NOT_FOUND);
        if (!contacts.unlocked(m)) throw new AppException(ErrorCode.CHAT_NOT_UNLOCKED);
        UUID other = m.getConsumer().getId().equals(actor) ? m.getProvider().getId() : m.getConsumer().getId();
        return verifiedFace(other);
    }
    @Override public void requireNoOpenAppeal(UUID user) {
        if (appeals.existsByUserIdAndStatusIn(user, OPEN_APPEALS)) throw new AppException(ErrorCode.IDENTITY_APPEAL_BUSY);
    }
    private String accountName(UUID id) {
        return id == null ? null : users.findNameById(id).map(UserRepository.Name::getFullName).orElse("");
    }
    private Appeal appealSummary(com.handsfree.be.entity.IdentityAppeal a) {
        return new Appeal(a.getId(), a.getUserId(), a.getStatus(), a.getNote(), a.getReason(), a.getCreatedAt(),
            a.getResolvedAt(), a.getClaimedBy(), a.getClaimedAt(), crypto.text(a.getFullName()),
            crypto.text(a.getDocumentNumber()), a.getSimilarity(), crypto.text(a.getDocumentData()), accountName(a.getUserId()), accountName(a.getClaimedBy()));
    }
    @Override @org.springframework.transaction.annotation.Transactional
    public Appeal requestReview(UUID user, AppealRequest request) {
        if (access.active(user).getRole()!=com.handsfree.be.constant.UserRole.USER) throw new AppException(ErrorCode.FORBIDDEN);
        users.lockById(user).orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        var existing=appeals.findFirstByUserIdAndStatusIn(user,OPEN_APPEALS);
        if(existing.isPresent()) return appealSummary(existing.get());
        var d=submissions.lockById(user).orElseThrow(() -> new AppException(ErrorCode.IDENTITY_REQUIRED));
        var latest=appeals.findFirstByUserIdOrderByCreatedAtDesc(user).orElse(null);
        if(latest!=null && Objects.equals(latest.getSubmissionAt(),d.getSubmittedAt()))
            throw new AppException(ErrorCode.IDENTITY_REVIEW_CONFLICT);
        if(!List.of("REVIEW_REQUIRED","REJECTED").contains(d.getStatus()) || d.getSelfieImage()==null
                || d.getFaceImage()==null || d.getFrontImage()==null || d.getBackImage()==null)
            throw new AppException(ErrorCode.IDENTITY_REQUIRED);
        String note=request==null || request.note()==null ? "" : request.note().trim();
        if(note.length()>500) throw new AppException(ErrorCode.VALIDATION_FAILED);
        var a=new com.handsfree.be.entity.IdentityAppeal();a.setUserId(user);a.setStatus("REQUESTED");a.setNote(note);
        a.setCreatedAt(Instant.now());a.setSubmissionAt(d.getSubmittedAt());a.setSimilarity(d.getSimilarity());
        a.setFullName(d.getFullName());a.setDocumentNumber(d.getDocumentNumber());a.setDocumentData(d.getDocumentData());
        a.setFrontImage(d.getFrontImage());a.setBackImage(d.getBackImage());a.setFaceImage(d.getFaceImage());a.setSelfieImage(d.getSelfieImage());
        appeals.saveAndFlush(a);return appealSummary(a);
    }
    @Override @org.springframework.transaction.annotation.Transactional(readOnly=true)
    public Appeal latestAppeal(UUID user) {
        access.active(user);return appeals.findFirstByUserIdOrderByCreatedAtDesc(user).map(this::appealSummary).orElse(null);
    }
    private com.handsfree.be.entity.IdentityAppeal accessibleAppeal(UUID actor, UUID id) {
        var a=appeals.findById(id).orElseThrow(() -> new AppException(ErrorCode.IDENTITY_NOT_FOUND));
        if(!a.getUserId().equals(actor)) access.operator(actor,true);else access.active(actor);
        return a;
    }
    @Override @org.springframework.transaction.annotation.Transactional(readOnly=true)
    public Appeal appeal(UUID actor, UUID id) { return appealSummary(accessibleAppeal(actor,id)); }
    @Override @org.springframework.transaction.annotation.Transactional(readOnly=true)
    public byte[] appealImage(UUID actor, UUID id, String kind) {
        var a=accessibleAppeal(actor,id);
        byte[] bytes=switch(kind) {case "front" -> a.getFrontImage();case "back" -> a.getBackImage();
            case "face" -> a.getFaceImage();case "selfie" -> a.getSelfieImage();default -> null;};
        if(bytes==null) throw new AppException(ErrorCode.IDENTITY_NOT_FOUND);
        return crypto.decrypt(bytes);
    }
    @Override @org.springframework.transaction.annotation.Transactional(readOnly=true)
    public com.handsfree.be.dto.response.PageResponse<Appeal> appeals(UUID actor,int page,String state,String search) {
        return appeals(actor,page,state,search,10);
    }
    @Override @org.springframework.transaction.annotation.Transactional(readOnly=true)
    public com.handsfree.be.dto.response.PageResponse<Appeal> appeals(UUID actor,int page,String state,String search,int size) {
        OperatorPageSize.require(size);
        access.operator(actor,true);
        if(state==null || !List.of("","REQUESTED","PROCESSING","RESOLVED","REJECTED").contains(state)) throw new AppException(ErrorCode.VALIDATION_FAILED);
        if(search==null || search.length()>100) throw new AppException(ErrorCode.VALIDATION_FAILED);
        return com.handsfree.be.dto.response.PageResponse.from(appeals.search(state,search.trim().toLowerCase(Locale.ROOT),
            org.springframework.data.domain.PageRequest.of(Math.max(0,page),size)).map(a -> new Appeal(a.getId(),a.getUserId(),a.getStatus(),a.getNote(),a.getReason(),a.getCreatedAt(),a.getResolvedAt(),a.getClaimedBy(),a.getClaimedAt(),null,null,a.getSimilarity(),null,accountName(a.getUserId()),accountName(a.getClaimedBy()))));
    }
    private com.handsfree.be.entity.IdentityAppeal lockedAppeal(UUID actor,UUID id) {
        registry.lock();
        access.operator(actor,true);
        UUID owner=appeals.findOwner(id).orElseThrow(() -> new AppException(ErrorCode.IDENTITY_NOT_FOUND));
        users.lockById(owner).orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        return appeals.lockById(id).orElseThrow(() -> new AppException(ErrorCode.IDENTITY_NOT_FOUND));
    }
    @Override @org.springframework.transaction.annotation.Transactional
    public Appeal claimAppeal(UUID actor,UUID id,boolean release) {
        var a=lockedAppeal(actor,id);
        if(release) {
            if(!"PROCESSING".equals(a.getStatus()) || !actor.equals(a.getClaimedBy())) throw new AppException(ErrorCode.IDENTITY_REVIEW_CONFLICT);
            a.setStatus("REQUESTED");a.setClaimedBy(null);a.setClaimedAt(null);
        } else {
            if("PROCESSING".equals(a.getStatus()) && actor.equals(a.getClaimedBy())) return appealSummary(a);
            if(!"REQUESTED".equals(a.getStatus())) throw new AppException(ErrorCode.IDENTITY_REVIEW_CONFLICT);
            a.setStatus("PROCESSING");a.setClaimedBy(actor);a.setClaimedAt(Instant.now());
        }
        appeals.saveAndFlush(a);management.log(actor,release?"IDENTITY_RELEASE":"IDENTITY_CLAIM",id.toString());return appealSummary(a);
    }
    @Override @org.springframework.transaction.annotation.Transactional
    public Appeal resolveAppeal(UUID actor,UUID id,Review request) {
        var a=lockedAppeal(actor,id);
        claimForManualAction(actor, a);
        var d=submissions.lockById(a.getUserId()).orElseThrow(() -> new AppException(ErrorCode.IDENTITY_REVIEW_CONFLICT));
        if(!Objects.equals(a.getSubmissionAt(),d.getSubmittedAt()) || request==null) throw new AppException(ErrorCode.IDENTITY_REVIEW_CONFLICT);
        review(actor,a.getUserId(),new Review(request.approved(),d.getSubmittedAt(),request.fullName(),request.reason(),d.getVersion(),request.transferIdentity(),request.expectedIdentityOwner(),request.claimVersion(),request.warningToken()));
        return appealSummary(a);
    }
    private void claimForManualAction(UUID actor, com.handsfree.be.entity.IdentityAppeal appeal) {
        if (appeal == null) return;
        if ("REQUESTED".equals(appeal.getStatus()) && appeal.getClaimedBy() == null) {
            appeal.setStatus("PROCESSING");
            appeal.setClaimedBy(actor);
            appeal.setClaimedAt(Instant.now());
            management.log(actor, "IDENTITY_CLAIM", appeal.getId().toString());
            return;
        }
        if (!"PROCESSING".equals(appeal.getStatus()) || !actor.equals(appeal.getClaimedBy()))
            throw new AppException(ErrorCode.IDENTITY_REVIEW_CONFLICT);
    }

    private IdentityVerification get(UUID user) { return identities.findById(user).orElseThrow(() -> new AppException(ErrorCode.IDENTITY_NOT_FOUND)); }
    private byte[] jpeg(MultipartFile file) {
        try {
            if (file == null || file.isEmpty() || file.getSize() > 5 * 1024 * 1024 || !"image/jpeg".equals(file.getContentType()))
                throw new AppException(ErrorCode.IDENTITY_INVALID_MEDIA);
            byte[] raw = file.getBytes();
            if (raw.length < 3 || (raw[0] & 255) != 255 || (raw[1] & 255) != 216) throw new AppException(ErrorCode.IDENTITY_INVALID_MEDIA);
            java.awt.image.BufferedImage image;
            try (var input = ImageIO.createImageInputStream(new ByteArrayInputStream(raw))) {
                var readers = ImageIO.getImageReaders(input);
                if (!readers.hasNext()) throw new AppException(ErrorCode.IDENTITY_INVALID_MEDIA);
                var reader = readers.next();
                try {
                    reader.setInput(input);
                    int width = reader.getWidth(0), height = reader.getHeight(0);
                    if (width < 640 || height < 480 || width > 5000 || height > 5000)
                        throw new AppException(ErrorCode.IDENTITY_INVALID_MEDIA);
                    image = reader.read(0);
                } finally { reader.dispose(); }
            }
            if (image == null) throw new AppException(ErrorCode.IDENTITY_INVALID_MEDIA);
            // Re-encode: discard EXIF (including GPS), keep a safe JPEG to serve privately.
            var output = new ByteArrayOutputStream(); ImageIO.write(image, "jpg", output);
            if (output.size() > 5 * 1024 * 1024) throw new AppException(ErrorCode.IDENTITY_INVALID_MEDIA);
            return output.toByteArray();
        } catch (AppException e) { throw e; }
        catch (Exception e) { throw new AppException(ErrorCode.IDENTITY_INVALID_MEDIA); }
    }
    private byte[] video(MultipartFile file) {
        try {
            if (file == null || file.isEmpty() || file.getSize() > 10 * 1024 * 1024 || !"video/mp4".equals(file.getContentType()))
                throw new AppException(ErrorCode.IDENTITY_INVALID_MEDIA);
            byte[] raw = file.getBytes();
            if (raw.length < 12 || raw[4] != 'f' || raw[5] != 't' || raw[6] != 'y' || raw[7] != 'p')
                throw new AppException(ErrorCode.IDENTITY_INVALID_MEDIA);
            return raw;
        } catch (AppException e) { throw e; }
        catch (Exception e) { throw new AppException(ErrorCode.IDENTITY_INVALID_MEDIA); }
    }
}
