package android.view;
public class Surface {
 public boolean valid=true;
 public boolean isValid(){return valid;}
 public void release(){valid=false;}
}
