package fixture2;
public class Aweme {
 private final String id;private final Video video;public int type,privateStatus;public boolean deleted;
 public Aweme(String id,Video video){this.id=id;this.video=video;}public String getAid(){return id;}public Video getVideo(){return video;}
 public int getAwemeType(){return type;}public Aweme getStatus(){return this;}public boolean isDelete(){return deleted;}public boolean isPrivate(){return privateStatus!=0;}public int getPrivateStatus(){return privateStatus;}
}
