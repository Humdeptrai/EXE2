package com.handsfree.be.serviceImpl;
import com.handsfree.be.service.*;
import com.handsfree.be.entity.*;
import com.handsfree.be.repository.*;
import com.handsfree.be.constant.*;
import com.handsfree.be.exception.*;
import com.handsfree.be.properties.BusinessProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;
@Service @RequiredArgsConstructor
public class AdminConnectionDateServiceImpl implements AdminConnectionDateService {
 private final AccountAccess access;private final JobMatchRepository matches;private final ConnectionPaymentRepository payments;
 private final WalletEntryRepository entries;private final ManagementService audit;private final BusinessProperties business;
 private ConnectionPayment payment(UUID match){return payments.findByJobMatch_Id(match).orElseThrow(()->new AppException(ErrorCode.PAYMENT_MISMATCH));}
 private LocalDateTime local(Instant t){return t==null?null:LocalDateTime.ofInstant(t,business.zoneId()).withNano(0);}
 private Info info(ConnectionPayment p){return new Info(p.getJobMatch().getId(),local(p.getConsumerPaidAt()),local(p.getProviderPaidAt()),p.getConsumerPaidAt(),p.getProviderPaidAt(),business.zoneId().getId());}
 @Override @Transactional(readOnly=true) public Info get(UUID actor,UUID match){access.operator(actor,true);return info(payment(match));}
 // datetime-local shows seconds; preserve stored precision when that field was untouched.
 private Instant instant(LocalDateTime t,Instant previous){return t==null?null:t.equals(local(previous))?previous:t.atZone(business.zoneId()).toInstant();}
 private void move(ConnectionPayment p,JobMatch m,boolean consumer,Instant target){
  Instant previous=consumer?p.getConsumerPaidAt():p.getProviderPaidAt();
  PaymentStatus status=consumer?p.getConsumerPaymentStatus():p.getProviderPaymentStatus();
  PaymentMethod method=consumer?p.getConsumerPaymentMethod():p.getProviderPaymentMethod();
  if(previous==null&&target==null)return;
  if(previous==null||target==null||status!=PaymentStatus.PAID||method!=PaymentMethod.WALLET)throw new AppException(ErrorCode.VALIDATION_FAILED);
  if(previous.equals(target))return;
  UUID owner=consumer?m.getConsumer().getId():m.getProvider().getId();
  var e=entries.lockByKey("CONNECT:"+m.getId()+":"+owner).orElseThrow(()->new AppException(ErrorCode.PAYMENT_MISMATCH));
  var fee=consumer?p.getConsumerFee():p.getProviderFee();
  if(!"CONNECTION_FEE".equals(e.getKind())||!owner.equals(e.getOwnerId())||fee.negate().compareTo(e.getAmount())!=0)throw new AppException(ErrorCode.PAYMENT_MISMATCH);
  if(e.getOriginalOccurredAt()==null)e.setOriginalOccurredAt(e.getOccurredAt());
  e.setOccurredAt(target);entries.save(e);
  if(consumer){if(p.getOriginalConsumerPaidAt()==null)p.setOriginalConsumerPaidAt(previous);p.setConsumerPaidAt(target);}
  else {if(p.getOriginalProviderPaidAt()==null)p.setOriginalProviderPaidAt(previous);p.setProviderPaidAt(target);}
 }
 @Override @Transactional public Info update(UUID actor,UUID id,Change request){
  access.operator(actor,true);
  if(request.reason()==null||request.reason().isBlank()||request.reason().length()>500)throw new AppException(ErrorCode.VALIDATION_FAILED);
  var m=matches.lockForAdmin(id).orElseThrow(()->new AppException(ErrorCode.MATCH_NOT_FOUND));
  var p=payment(id);
  if(p.getStatus()==PaymentStatus.REFUNDED)throw new AppException(ErrorCode.VALIDATION_FAILED);
  if(!Objects.equals(p.getConsumerPaidAt(),request.expectedConsumerAt())||!Objects.equals(p.getProviderPaidAt(),request.expectedProviderAt()))throw new AppException(ErrorCode.DATA_CONFLICT);
  var oldConsumer=p.getConsumerPaidAt();var oldProvider=p.getProviderPaidAt();
  Instant consumer=instant(request.consumerAt(),oldConsumer),provider=instant(request.providerAt(),oldProvider);
  if(Objects.equals(oldConsumer,consumer)&&Objects.equals(oldProvider,provider))return info(p);
  move(p,m,true,consumer);move(p,m,false,provider);
  if(p.getStatus()==PaymentStatus.PAID && consumer!=null && provider!=null){
   Instant complete=consumer.isAfter(provider)?consumer:provider;
   if(p.getOriginalPaidAt()==null)p.setOriginalPaidAt(p.getPaidAt());p.setPaidAt(complete);
   if(m.getConnectionSucceededAt()!=null){if(m.getOriginalConnectionSucceededAt()==null)m.setOriginalConnectionSucceededAt(m.getConnectionSucceededAt());m.setConnectionSucceededAt(complete);}
   if(m.getChatUnlockedAt()!=null){if(m.getOriginalChatUnlockedAt()==null)m.setOriginalChatUnlockedAt(m.getChatUnlockedAt());m.setChatUnlockedAt(complete);}
  }
  payments.save(p);matches.save(m);
  audit.log(actor,"CONNECTION_DATE_CHANGE","match="+id+" oldConsumer="+oldConsumer+" newConsumer="+consumer+" oldProvider="+oldProvider+" newProvider="+provider+" reason="+request.reason().trim());
  return info(p);
 }
}
