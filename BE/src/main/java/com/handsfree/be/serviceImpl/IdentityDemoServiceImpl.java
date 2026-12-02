package com.handsfree.be.serviceImpl;

import com.handsfree.be.service.IdentityDemoService;
import com.handsfree.be.exception.*;
import org.springframework.stereotype.Service;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.*;

/** Deterministic SVG illustrations: no external generation, database writes or real document format. */
@Service
public class IdentityDemoServiceImpl implements IdentityDemoService {
 public Profile profile(UUID user,String accountName) {
  String name=Normalizer.normalize(accountName==null?"TAI KHOAN DEMO":accountName,Normalizer.Form.NFD)
   .replaceAll("\\p{M}+", "").replace('đ','d').replace('Đ','D').toUpperCase(Locale.ROOT).replaceAll("[^A-Z .\'-]", " ").trim().replaceAll("\\s+"," ");
  if(name.length()<2)name="TAI KHOAN DEMO";
  return new Profile(name,"DEMO-"+user.toString().replace("-","").toUpperCase(Locale.ROOT),"demo-v1-"+user);
 }
 private String xml(String s){return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;").replace("'","&apos;");}
 private String shortText(String s,int limit){return xml(s.length()>limit?s.substring(0,limit-1)+"…":s);}
 private String portrait(UUID user){
  int seed=user.hashCode();String[] skin={"#efc5a7","#d7a384","#b77f62","#e3b697"},shirt={"#147c89","#526f9d","#8a5f82","#4f8269"};
  String skinColor=skin[Math.floorMod(seed,skin.length)],shirtColor=shirt[Math.floorMod(seed>>>4,shirt.length)];
  int eye=112+Math.floorMod(seed>>>8,10),hair=27+Math.floorMod(seed>>>12,12);
  return "<rect width='320' height='400' rx='18' fill='#e3f1f3'/><path d='M40 400 Q38 280 160 281 Q282 280 280 400' fill='"+shirtColor+"'/>"
   +"<rect x='136' y='240' width='48' height='66' rx='18' fill='"+skinColor+"'/><ellipse cx='160' cy='168' rx='90' ry='112' fill='"+skinColor+"'/>"
   +"<path d='M70 165 Q48 35 158 40 Q273 35 251 164 L226 104 Q160 "+hair+" 94 112 Z' fill='#343d43'/>"
   +"<path d='M98 141 Q116 131 133 141 M187 141 Q205 131 222 141' stroke='#4d3730' stroke-width='6' fill='none'/>"
   +"<ellipse cx='"+eye+"' cy='162' rx='7' ry='9' fill='#303a41'/><ellipse cx='"+(320-eye)+"' cy='162' rx='7' ry='9' fill='#303a41'/>"
   +"<path d='M158 172 L150 205 L166 205 M129 229 Q160 246 191 229' stroke='#8b5d4e' stroke-width='5' fill='none' stroke-linecap='round'/>"
   +"<rect x='14' y='345' width='292' height='40' rx='8' fill='#ffffff' fill-opacity='.94'/><text x='160' y='371' text-anchor='middle' font-size='19' font-weight='700' fill='#53646b'>KHUÔN MẶT MINH HOẠ · DEMO</text>";
 }
 public byte[] image(UUID user,String accountName,String kind){
  if(!Set.of("face","selfie","front","back").contains(kind))throw new AppException(ErrorCode.VALIDATION_FAILED);
  var p=profile(user,accountName);String content;
  if(kind.equals("face")||kind.equals("selfie"))content="<svg xmlns='http://www.w3.org/2000/svg' width='640' height='900' viewBox='0 0 640 900'><rect width='640' height='900' fill='#f4f8f9'/><g transform='translate(32 22) scale(1.8)'>"+portrait(user)+"</g><text x='320' y='795' text-anchor='middle' font-size='29' font-weight='700' fill='#17414a'>"+(kind.equals("selfie")?"SELFIE MẪU":"ẢNH KHUÔN MẶT MẪU")+"</text><text x='320' y='841' text-anchor='middle' font-size='21' fill='#546e76'>Không phải ảnh chụp hoặc bằng chứng xác minh</text></svg>";
  else{
   String fields=kind.equals("front")?"<g transform='translate(40 130) scale(.9)'>"+portrait(user)+"</g><text x='360' y='180' font-size='22'>HỌ TÊN THEO TÀI KHOẢN</text><text x='360' y='225' font-size='29' font-weight='700'>"+shortText(p.fullName(),29)+"</text><text x='360' y='290' font-size='22'>MÃ HỒ SƠ MẪU (KHÔNG PHẢI SỐ CCCD)</text><text x='360' y='334' font-size='21'>"+xml(p.documentNumber())+"</text><text x='360' y='400' font-size='23'>Mặt trước · dữ liệu tạo sinh cho dự án cá nhân</text>"
    :"<text x='55' y='180' font-size='28' font-weight='700'>MẶT SAU · HỒ SƠ MINH HOẠ</text><text x='55' y='250' font-size='24'>Tên: "+shortText(p.fullName(),38)+"</text><text x='55' y='305' font-size='22'>Mã: "+xml(p.documentNumber())+"</text><text x='55' y='375' font-size='23'>Không có con dấu, chữ ký hoặc mã xác minh của cơ quan nhà nước.</text><text x='55' y='430' font-size='23'>Chỉ dùng để trình diễn giao diện HandsFree.</text>";
   content="<svg xmlns='http://www.w3.org/2000/svg' width='1000' height='630' viewBox='0 0 1000 630'><rect x='2' y='2' width='996' height='626' rx='30' fill='#eff7f8' stroke='#a0c4c9' stroke-width='4'/><g font-family='sans-serif' fill='#234a54'><text x='42' y='64' font-size='34' font-weight='700'>THẺ HỒ SƠ DEMO · HANDSFREE</text><text x='42' y='105' font-size='22'>MINH HOẠ CCCD · KHÔNG CÓ GIÁ TRỊ SỬ DỤNG</text>"+fields+"<text x='500' y='565' text-anchor='middle' font-size='42' font-weight='900' fill='#a65b2b'>DỮ LIỆU MẪU · KHÔNG PHẢI GIẤY TỜ THẬT</text></g></svg>";
  }
  return content.getBytes(StandardCharsets.UTF_8);
 }
}
