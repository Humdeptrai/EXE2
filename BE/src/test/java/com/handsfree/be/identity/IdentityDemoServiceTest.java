package com.handsfree.be.identity;
import com.handsfree.be.serviceImpl.IdentityDemoServiceImpl;
import org.junit.jupiter.api.Test;
import java.util.*;
import java.io.*;
import javax.xml.parsers.DocumentBuilderFactory;
import static org.junit.jupiter.api.Assertions.*;
class IdentityDemoServiceTest {
 @Test void illustrationsAreDeterministicValidSvgAndClearlyMarked()throws Exception {
  var service=new IdentityDemoServiceImpl();UUID id=UUID.randomUUID();
  for(String kind:List.of("face","selfie","front","back")){
   byte[] svg=service.image(id,"Test <script> & account",kind);assertArrayEquals(svg,service.image(id,"Test <script> & account",kind));
   var document=DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new ByteArrayInputStream(svg));assertEquals("svg",document.getDocumentElement().getNodeName());
   assertTrue(document.getDocumentElement().getTextContent().contains("DEMO")||kind.equals("face")||kind.equals("selfie"));assertEquals(0,document.getElementsByTagName("script").getLength());
   if(kind.equals("front")||kind.equals("back"))assertTrue(document.getDocumentElement().getTextContent().contains("KHÔNG PHẢI GIẤY TỜ THẬT"));
  }
 }
 @Test void demoIdentifiersCannotBeMistakenForRealDocumentNumbers(){var s=new IdentityDemoServiceImpl();var first=s.profile(UUID.randomUUID(),"Đào Hồng Lang");var second=s.profile(UUID.randomUUID(),"Đào Hồng Lang");assertEquals("DAO HONG LANG",first.fullName());assertTrue(first.documentNumber().startsWith("DEMO-"));assertFalse(first.documentNumber().matches("[0-9]{12}"));assertNotEquals(first.documentNumber(),second.documentNumber());}
}
