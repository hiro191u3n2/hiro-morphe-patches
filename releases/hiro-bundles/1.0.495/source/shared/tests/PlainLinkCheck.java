/* SPDX-License-Identifier: GPL-3.0-only */
import android.content.Intent;
import android.net.Uri;
import app.hiro.tiktoklink.runtime.PlainVideoLink;
public class PlainLinkCheck {
  public static void main(String[] args){
    String suffix="?utm_campaign=client_share";
    int count=0;
    for (String host:new String[]{"www.tiktok.com","us.tiktok.com","tiktok.com","www.tiktok.com.bad.example","www.tiktok.com@bad.example","bad.example@www.tiktok.com","example.com"}) {
       for (String path:new String[]{"/@foo/video/123","/@foo/video/123/","/@foo/video/0","/@foo/video/123?a=1","/@foo","/@foo/photo/123"}) {
         for (String action:new String[]{Intent.ACTION_VIEW,Intent.ACTION_MAIN}) {
           String url="https://"+host+path;
           boolean admitted=(host.equals("www.tiktok.com")||host.equals("us.tiktok.com")||host.equals("tiktok.com"))
             && (path.equals("/@foo/video/123")||path.equals("/@foo/video/123/")) && action.equals(Intent.ACTION_VIEW);
           Intent intent=new Intent(action).setDataAndType(Uri.parse(url),"video/mp4");
           PlainVideoLink.onNewIntent(intent);
           PlainVideoLink.onNewIntent(intent);
           if (!(url+(admitted?suffix:"")).equals(intent.getDataString())||!"video/mp4".equals(intent.getType()))
             throw new AssertionError(url);
           count++;
         }
       }
    }
    System.out.println("PASS "+count+" double-entry normalization cases and preserved MIME types.");
  }
}
