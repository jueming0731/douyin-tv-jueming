package f.b.a.a.a.g.d.h;
import com.ss.android.ugc.aweme.base.model.UrlModel;
/** AlbumInfoStruct boundary fixture (短剧 album): only the getters the TV card page reads. */
public final class c {
 private final String id,title,score;private final int seqs;private final UrlModel cover;
 public c(String id,String title,String score,int seqs,String cover){this.id=id;this.title=title;this.score=score;this.seqs=seqs;this.cover=new UrlModel(cover);}
 public String getAlbumId(){return id;}public String getTitle(){return title;}public String getScore(){return score;}public int getSeqsCount(){return seqs;}
 public UrlModel getCover(){return cover;}public UrlModel getLandScopeCoverOrDefault(){return cover;}
}
