package com.dmv.hud;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.location.*;
import android.os.Bundle;
import android.webkit.WebView;
import java.util.Locale;

public class MapActivity extends Activity implements LocationListener {
    private WebView web;
    private Location last;
    private float meters;

    private static final String HTML =
        "<meta name='viewport' content='width=device-width,initial-scale=1'>"
        + "<link rel='stylesheet' href='https://cdnjs.cloudflare.com/ajax/libs/leaflet/1.9.4/leaflet.min.css'>"
        + "<script src='https://cdnjs.cloudflare.com/ajax/libs/leaflet/1.9.4/leaflet.min.js'></script>"
        + "<style>body{margin:0;background:#000;color:#fff;font-family:sans-serif}"
        + "#m{position:fixed;top:60px;bottom:60px;left:0;right:0}"
        + "#info,#bar{position:fixed;left:0;right:0;height:60px;display:flex;background:#111}"
        + "#info{top:0;align-items:center;justify-content:space-around;font-size:20px;color:#F5C451}"
        + "#bar{bottom:0}button{flex:1;border:1px solid #333;background:#222;color:#fff;font-size:16px}"
        + "#big{position:fixed;top:60px;bottom:60px;left:0;right:0;background:#000;z-index:999;"
        + "display:none;align-items:center;justify-content:center}"
        + "#b{font-size:200px;color:#00E676}#a{font-size:34px;color:#f00;text-align:center}</style>"
        + "<div id='info'><span id='t'></span><span id='v'>-- km/h</span><span id='k'>0.0 km</span></div>"
        + "<div id='m'></div><div id='big'><div id='b'>&#9650;</div></div>"
        + "<div id='bar'><button onclick='mode(0)'>Vệ tinh</button>"
        + "<button onclick='mode(1)'>2D</button><button onclick='mode(2)'>Mũi tên</button></div>"
        + "<script>function $(i){return document.getElementById(i)}"
        + "setInterval(function(){$('t').textContent=new Date().toTimeString().slice(0,5)},1000);"
        + "var m=L.map('m',{zoomControl:false}).setView([16,107],5);"
        + "var s=L.tileLayer('https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}',{maxZoom:19,attribution:'Esri'});"
        + "var d=L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png',{maxZoom:19,attribution:'OpenStreetMap'}).addTo(m);"
        + "var me=L.marker([16,107],{icon:L.divIcon({className:'',html:'<div id=a>&#9650;</div>',iconSize:[40,40]})}).addTo(m);"
        + "function mode(x){m.removeLayer(s);m.removeLayer(d);if(x==0)s.addTo(m);if(x==1)d.addTo(m);"
        + "$('big').style.display=x==2?'flex':'none'}"
        + "var first=true;function u(y,x,v,h,k){me.setLatLng([y,x]);"
        + "if(first){m.setView([y,x],17);first=false}else m.panTo([y,x]);"
        + "$('v').textContent=v+' km/h';$('k').textContent=k+' km';"
        + "if(h>=0){$('a').style.transform=$('b').style.transform='rotate('+h+'deg)'}}</script>";

    @SuppressLint("SetJavaScriptEnabled")
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setUserAgentString(web.getSettings().getUserAgentString() + " DMV-HUD");
        web.setKeepScreenOn(true);
        web.setFitsSystemWindows(true);
        web.loadDataWithBaseURL("https://github.com/duongvang206-source/dmv-hud-app",
                HTML, "text/html", "utf-8", null);
        setContentView(web);
    }

    @Override protected void onResume() {
        super.onResume();
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED)
            getSystemService(LocationManager.class)
                    .requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, this);
    }

    @Override protected void onPause() {
        super.onPause();
        getSystemService(LocationManager.class).removeUpdates(this);
        last = null;
    }

    @Override public void onLocationChanged(Location l) {
        if (l.getAccuracy() > 30) return;
        if (last != null && l.getSpeed() > 1) meters += last.distanceTo(l);
        last = l;
        web.evaluateJavascript(String.format(Locale.US, "u(%f,%f,%d,%f,'%.1f')",
                l.getLatitude(), l.getLongitude(), Math.round(l.getSpeed() * 3.6f),
                l.hasBearing() ? l.getBearing() : -1f, meters / 1000), null);
    }

    @Override public void onProviderEnabled(String p) {}
    @Override public void onProviderDisabled(String p) {}
    @Override public void onStatusChanged(String p, int s, Bundle b) {}
}
