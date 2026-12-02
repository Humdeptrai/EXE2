package com.handsfree.be.serviceImpl;

import com.handsfree.be.repository.*;
import com.handsfree.be.service.IdentityApprovalCheckService;
import com.handsfree.be.exception.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Value;
import tools.jackson.databind.ObjectMapper;
import java.util.*;

/** Advisory checks for ADMIN approvals. Does not claim/reassign identities or alter automatic verification. */
@Service @RequiredArgsConstructor
public class IdentityApprovalCheckServiceImpl implements IdentityApprovalCheckService {
 private final AccountAccess access;
 private final UserRepository users;
 private final IdentityRepository identities;
 private final IdentitySubmissionRepository submissions;
 private final IdentityClaimRepository claims;
 private final IdentityProgressRepository progress;
 private final IdentityCrypto crypto;
 private final ObjectMapper json;
 @Value("${IDENTITY_DUPLICATE_FACE_THRESHOLD:0.55}") private double threshold;
 private record Evidence(UUID user, String source, long version, String numberKey, double[] vector, String front, String back, boolean hasFace) {}
 private double[] vector(String data) {
  if (data == null) return null;
  try {
   var node=json.readTree(data);
   if (!"sface-2021dec-128".equals(node.path("faceModel").asString(""))) return null;
   var embedding=node.path("faceEmbedding");
   if(embedding.isArray()&&embedding.size()==1&&embedding.get(0).isArray())embedding=embedding.get(0);
   return validVector(json.treeToValue(embedding, double[].class));
  } catch (Exception e) { return null; }
 }
 private double[] validVector(double[] v) {
  if(v==null || v.length!=128)return null;
  double norm=0;for(double n:v){if(!Double.isFinite(n))return null;norm+=n*n;}
  return Double.isFinite(norm)&&norm>0?v:null;
 }
 private String digest(String data,String field) {
  try {String value=json.readTree(data).path(field).asString("");return value.matches("[a-f0-9]{64}")?value:null;}
  catch(Exception e){return null;}
 }
 private Evidence evidence(IdentityApprovalEvidence row,String source) {
  String number=crypto.text(row.getDocumentNumber()),data=crypto.text(row.getDocumentData());
  if(source.equals("progress"))data=checkpointEvidence(data);
  return new Evidence(row.getUserId(),source,row.getVersion(),number!=null&&number.matches("[0-9]{12}")?crypto.fingerprint(number):null,
   vector(data),digest(data,"frontDigest"),digest(data,"backDigest"),row.getHasFace());
 }
 private String checkpointEvidence(String token) {
  if(token==null)return null;
  try {
   // Checkpoints were accepted and encrypted by the server; reuse their embedding without calling the worker.
   var payload=json.readTree(Base64.getDecoder().decode(token.substring(0,token.lastIndexOf('.'))));
   if(payload.path("policyVersion").asInt()!=4)return null;
   var evidence=json.createObjectNode();evidence.put("faceModel","sface-2021dec-128");evidence.set("faceEmbedding",payload.path("reference"));
   evidence.put("frontDigest",payload.path("documents").path("front").path("digest").asString(""));
   evidence.put("backDigest",payload.path("documents").path("back").path("digest").asString(""));
   return json.writeValueAsString(evidence);
  } catch(Exception e){return null;}
 }
 private double cosine(double[] a,double[] b){double dot=0,aa=0,bb=0;for(int i=0;i<128;i++){dot+=a[i]*b[i];aa+=a[i]*a[i];bb+=b[i]*b[i];}return dot/Math.sqrt(aa*bb);}
 @Override @Transactional(readOnly=true)
 public List<Check> inspect(UUID actor,List<UUID> userIds) {
  access.operator(actor,true);
  if(userIds==null||userIds.isEmpty()||userIds.size()>100||userIds.stream().anyMatch(Objects::isNull))throw new AppException(ErrorCode.VALIDATION_FAILED);
  if(!Double.isFinite(threshold)||threshold<.45||threshold>=1)throw new AppException(ErrorCode.IDENTITY_REGISTRY_NOT_READY);
  var all=new ArrayList<Evidence>();
  identities.findApprovalEvidence().forEach(r->all.add(evidence(r,"active")));
  progress.findApprovalEvidence().forEach(r->all.add(evidence(r,"progress")));
  submissions.findApprovalEvidence().forEach(r->all.add(evidence(r,"draft")));
  for(var claim:claims.findAll()) {
   double[] face=null;
   if(claim.getFaceVector()!=null)try{face=validVector(json.readValue(crypto.text(claim.getFaceVector()),double[].class));}catch(Exception ignored){ /* reported as incomplete */ }
   all.add(new Evidence(claim.getOwnerId(),"registry",claim.getVersion(),claim.getDocumentKey(),face,claim.getFrontDigest(),claim.getBackDigest(),true));
  }
  // Resolve all names/emails in one query. Includes pending, rejected and ADMIN-approved accounts.
  var ids=new HashSet<>(userIds);all.forEach(e->ids.add(e.user()));
  var accounts=new HashMap<UUID,UserRepository.AuditActor>();users.findAuditActorsByIdIn(ids).forEach(u->accounts.put(u.getId(),u));
  var indexed=new HashSet<UUID>();all.stream().filter(e->e.vector()!=null).forEach(e->indexed.add(e.user()));
  String versions=all.stream().sorted(Comparator.comparing((Evidence e)->e.user().toString()).thenComparing(Evidence::source).thenComparing(e->Objects.toString(e.numberKey(),"")))
   .map(e->e.user()+":"+e.source()+":"+e.version()+":"+e.numberKey()).collect(java.util.stream.Collectors.joining("|"));
  var result=new ArrayList<Check>();
  for(UUID user:userIds) {
   var account=accounts.get(user);if(account==null)throw new AppException(ErrorCode.USER_NOT_FOUND);
   var own=all.stream().filter(e->e.user().equals(user)).toList();
   var drafts=own.stream().filter(e->e.source().equals("draft")).toList();
   var candidates=drafts.isEmpty()?own:drafts;
   boolean incomplete=candidates.isEmpty()||candidates.stream().noneMatch(e->e.numberKey()!=null)||candidates.stream().noneMatch(e->e.vector()!=null);
   // Old images without an indexed embedding cannot be declared conflict-free.
   for(var old:all)if(!old.user().equals(user)&&old.hasFace()&&old.vector()==null
     &&!indexed.contains(old.user()))incomplete=true;
   var conflicts=new TreeMap<String,Conflict>();
   for(var candidate:candidates)for(var old:all) {
    if(old.user().equals(user))continue; // Same account's retained identity is not another user.
    var related=accounts.get(old.user());
    if(candidate.numberKey()!=null&&candidate.numberKey().equals(old.numberKey()))add(conflicts,old.user(),related,"DOCUMENT",null);
    if(candidate.front()!=null&&candidate.front().equals(old.front())||candidate.back()!=null&&candidate.back().equals(old.back()))add(conflicts,old.user(),related,"IMAGE",null);
    if(candidate.vector()!=null&&old.vector()!=null){double score=cosine(candidate.vector(),old.vector());if(score>=threshold)add(conflicts,old.user(),related,"FACE",score);}
   }
   var found=List.copyOf(conflicts.values());
   boolean document=found.stream().anyMatch(c->c.kind().equals("DOCUMENT")),face=found.stream().anyMatch(c->c.kind().equals("FACE"));
   String message=document&&face?"Trùng số CCCD và nghi trùng khuôn mặt với tài khoản khác.":document?"Trùng số CCCD với tài khoản khác.":face?"Nghi trùng khuôn mặt với tài khoản khác.":!found.isEmpty()?"Ảnh CCCD đã xuất hiện trong hồ sơ khác.":"Chưa phát hiện trùng danh tính trong dữ liệu có thể đối chiếu.";
   if(incomplete)message+=" Thiếu số CCCD hoặc dữ liệu khuôn mặt ở hồ sơ này / hồ sơ cũ; chưa thể kết luận không trùng. ADMIN cần kiểm tra thêm.";
   // Bind acknowledgement to this evidence snapshot and findings, so changed dossiers need a fresh confirmation.
   String token=crypto.approvalToken(user+"|"+threshold+"|"+versions+"|"+incomplete+"|"+found);
   result.add(new Check(user,account.getFullName(),account.getEmail(),found,incomplete,message,token));
  }
  return List.copyOf(result);
 }
 private void add(Map<String,Conflict> found,UUID user,UserRepository.AuditActor related,String kind,Double score) {
  String key=user+":"+kind;var previous=found.get(key);
  if(previous==null||score!=null&&(previous.similarity()==null||score>previous.similarity()))
   found.put(key,new Conflict(user,related==null?"Tài khoản cũ":related.getFullName(),related==null?null:related.getEmail(),kind,score));
 }
}
