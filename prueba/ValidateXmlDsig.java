import java.io.File;
import java.security.Key;
import java.security.PublicKey;
import java.security.cert.X509Certificate;
import java.util.Collections;
import javax.xml.crypto.AlgorithmMethod;
import javax.xml.crypto.KeySelector;
import javax.xml.crypto.KeySelectorException;
import javax.xml.crypto.KeySelectorResult;
import javax.xml.crypto.XMLCryptoContext;
import javax.xml.crypto.dsig.XMLSignature;
import javax.xml.crypto.dsig.XMLSignatureFactory;
import javax.xml.crypto.dsig.dom.DOMValidateContext;
import javax.xml.crypto.dsig.keyinfo.KeyInfo;
import javax.xml.crypto.dsig.keyinfo.X509Data;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.*;

public class ValidateXmlDsig {
  static class CertKeySelector extends KeySelector {
    public KeySelectorResult select(KeyInfo ki, Purpose purpose, AlgorithmMethod method, XMLCryptoContext context) throws KeySelectorException {
      for (Object item : ki.getContent()) {
        if (item instanceof X509Data) {
          for (Object x : ((X509Data)item).getContent()) {
            if (x instanceof X509Certificate) {
              PublicKey pk = ((X509Certificate)x).getPublicKey();
              return () -> pk;
            }
          }
        }
      }
      throw new KeySelectorException("No se encontró X509Certificate en KeyInfo");
    }
  }
  public static void main(String[] args) throws Exception {
    DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
    dbf.setNamespaceAware(true);
    Document doc = dbf.newDocumentBuilder().parse(new File(args[0]));
    String ds = XMLSignature.XMLNS;
    NodeList sigs = doc.getElementsByTagNameNS(ds, "Signature");
    if (sigs.getLength() != 1) throw new IllegalStateException("Se esperaba una Signature; encontradas=" + sigs.getLength());
    Element signatureElement = (Element)sigs.item(0);
    NodeList all = doc.getElementsByTagName("*");
    int ids = 0;
    for (int i=0; i<all.getLength(); i++) {
      Element e=(Element)all.item(i);
      if (e.hasAttribute("Id")) { e.setIdAttribute("Id", true); ids++; }
      if (e.hasAttributeNS("http://www.w3.org/XML/1998/namespace", "id")) e.setIdAttributeNS("http://www.w3.org/XML/1998/namespace", "id", true);
    }
    DOMValidateContext ctx = new DOMValidateContext(new CertKeySelector(), signatureElement);
    ctx.setProperty("org.jcp.xml.dsig.secureValidation", Boolean.TRUE);
    XMLSignatureFactory fac = XMLSignatureFactory.getInstance("DOM");
    XMLSignature sig = fac.unmarshalXMLSignature(ctx);
    System.out.println("Provider=" + fac.getProvider());
    System.out.println("SecureValidation=true; registered Id attributes=" + ids);
    System.out.println("SignatureValue=" + sig.getSignatureValue().validate(ctx));
    int i=0;
    for (Object o : sig.getSignedInfo().getReferences()) {
      javax.xml.crypto.dsig.Reference ref=(javax.xml.crypto.dsig.Reference)o;
      boolean ok=ref.validate(ctx);
      System.out.println("Reference["+(i++)+"] URI="+ref.getURI()+" VALID="+ok+" digest="+ref.getDigestValue());
    }
    System.out.println("SignatureComplete=" + sig.validate(ctx));
  }
}
