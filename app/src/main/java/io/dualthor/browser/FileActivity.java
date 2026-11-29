package io.dualthor.browser;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.hardware.display.DisplayManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** Two independent SAF directory panes; providers retain control of storage access. */
public final class FileActivity extends Activity implements DisplayManager.DisplayListener {
    private final Pane[] panes = {new Pane(), new Pane()};
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private DisplayManager displays;
    private LinearLayout root;
    private Presentation secondary;
    private boolean started, busy;
    private boolean dark;
    private boolean allFilesGranted;
    private int active;
    private static final String DIR = DocumentsContract.Document.MIME_TYPE_DIR;
    private static final class Entry {
        Uri uri; String name, mime; long size, modified;
        boolean directory() { return DIR.equals(mime); }
    }
    private static final class Pane {
        Uri tree;
        final ArrayList<Uri> path = new ArrayList<>();
        final ArrayList<String> names = new ArrayList<>();
        Entry selected;
        final LinkedHashMap<Uri, Entry> checked = new LinkedHashMap<>();
        final ArrayList<Entry> entries = new ArrayList<>();
        String query = "";
        int sort;
        boolean hidden;
        LinearLayout view, list;
        TextView status;
        int generation;
        Uri current() { return path.isEmpty() ? null : path.get(path.size()-1); }
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        dark = getSharedPreferences("files",0).getBoolean("dark",false);
        displays = getSystemService(DisplayManager.class);
        for (int i=0;i<2;i++) {
            String saved = getSharedPreferences("files",0).getString("tree"+i,null);
            if (saved!=null) {
                Pane p=panes[i]; p.tree=Uri.parse(saved);
                p.path.add(local(p.tree)?p.tree:DocumentsContract.buildDocumentUriUsingTree(p.tree,DocumentsContract.getTreeDocumentId(p.tree)));
                p.names.add(local(p.tree)?new File(p.tree.getPath()).equals(android.os.Environment.getExternalStorageDirectory())?"内部存储":"存储卷 "+new File(p.tree.getPath()).getName():"授权目录");
            }
        }
        root=new LinearLayout(this); setContentView(root);
        immersive(getWindow()); rebuild(null);
    }
    private void immersive(Window w) {
        w.getDecorView().setSystemUiVisibility(5894|View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }
    @Override protected void onStart() { super.onStart(); started=true; displays.registerDisplayListener(this,null); updateDisplays(); }
    @Override protected void onResume() {
        super.onResume();
        boolean granted=StorageAccess.granted();
        boolean changed=granted!=allFilesGranted;
        allFilesGranted=granted;
        if(granted) for(int i=0;i<panes.length;i++) if(panes[i].tree==null) {
            setLocalRoot(i,android.os.Environment.getExternalStorageDirectory()); changed=true;
        }
        if(changed) {for(Pane p:panes){p.checked.clear();p.selected=null;}rebuild(secondary);}
        if(android.os.Build.VERSION.SDK_INT>=30&&!granted&&!getSharedPreferences("files",0).getBoolean("accessIntroShown",false)) {
            getSharedPreferences("files",0).edit().putBoolean("accessIntroShown",true).apply();
            new AlertDialog.Builder(dialogContext()).setTitle("开启文件管理权限")
                .setMessage("开启“所有文件访问权限”后，可直接管理内部存储、下载目录和可用 SD 卡。请在接下来的系统页面手动开启开关。也可以继续按文件夹授权。")
                .setPositiveButton("前往开启",(d,w)->requestAllFiles())
                .setNegativeButton("按文件夹授权",(d,w)->chooseTree(0)).setNeutralButton("稍后",null).show();
        }
    }
    @Override protected void onStop() { started=false; displays.unregisterDisplayListener(this); dismissSecondary(); super.onStop(); }
    @Override protected void onDestroy() { worker.shutdown(); super.onDestroy(); }
    @Override public void onDisplayAdded(int id) { updateDisplays(); }
    @Override public void onDisplayRemoved(int id) { updateDisplays(); }
    @Override public void onDisplayChanged(int id) { updateDisplays(); }
    private void dismissSecondary() {
        Presentation old=secondary; secondary=null;
        if(old!=null) old.dismiss();
        rebuild(null);
    }
    private void updateDisplays() {
        if(!started) return;
        Display target=null;
        for(Display d:displays.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION))
            if(d.getDisplayId()!=getWindowManager().getDefaultDisplay().getDisplayId() && d.getState()!=Display.STATE_OFF) { target=d; break; }
        if(secondary!=null && secondary.isShowing() && target!=null && secondary.getDisplay().getDisplayId()==target.getDisplayId()) return;
        dismissSecondary();
        if(target==null) return;
        Presentation candidate=new Presentation(this,target,android.R.style.Theme_Material_Light_NoActionBar);
        try {
            candidate.show(); secondary=candidate;
            candidate.setOnDismissListener(d->{ if(secondary==candidate) { secondary=null; rebuild(null); } });
            rebuild(candidate); immersive(candidate.getWindow());
        } catch(WindowManager.InvalidDisplayException | WindowManager.BadTokenException e) { dismissSecondary(); }
    }
    private void rebuild(Presentation display) {
        root.removeAllViews();
        root.addView(buildPane(this,0),new LinearLayout.LayoutParams(0,-1,1));
        if(display==null) root.addView(buildPane(this,1),new LinearLayout.LayoutParams(0,-1,1));
        else display.setContentView(buildPane(display.getContext(),1));
    }
    private LinearLayout column(Context c) { LinearLayout v=new LinearLayout(c); v.setOrientation(LinearLayout.VERTICAL); return v; }
    private TextView label(Context c,String text,int size) {
        TextView t=new TextView(c); t.setText(text); t.setTextSize(size); t.setTextColor(dark?0xffd1dbe4:0xff515b66); t.setPadding(12,10,12,10); return t;
    }
    private Button key(Context c,String text,Runnable action) {
        Button b=new Button(c); b.setText(text); b.setTextSize(13); b.setAllCaps(false); b.setTextColor(dark?0xffe2eaf0:0xff252a2f);
        android.graphics.drawable.GradientDrawable face=new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,dark?new int[]{0xff424d59,0xff28313d}:new int[]{0xffffffff,0xffedf0f3});
        face.setCornerRadius(BrowserDeck.dp(c,12)); face.setStroke(BrowserDeck.dp(c,1),dark?0xff566575:0xffcbd2d9);
        b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x22515b66),face,null));
        b.setElevation(BrowserDeck.dp(c,2)); b.setOnClickListener(v->action.run()); return b;
    }
    private void buttons(LinearLayout box,Context c,String[] titles,Runnable[] actions) {
        LinearLayout row=new LinearLayout(c);
        for(int i=0;i<titles.length;i++) { LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,BrowserDeck.dp(c,48),1); lp.setMargins(3,4,3,4); row.addView(key(c,titles[i],actions[i]),lp); }
        box.addView(row);
    }
    private View buildPane(Context c,int index) {
        Pane p=panes[index]; LinearLayout box=column(c); p.view=box;
        box.setPadding(8,4,8,4);
        if(dark) box.setBackgroundColor(0xff1b232d); else box.setBackground(BrowserDeck.fileWallpaper(c));
        LinearLayout header = new LinearLayout(c);
        header.setGravity(Gravity.CENTER_VERTICAL);
        icon(header,c,R.drawable.ic_back,"上一级",()->up(index));
        String path=p.names.isEmpty()?"选择目录":TextUtils.join(" / ",p.names);
        TextView breadcrumb=label(c,path,12); breadcrumb.setSingleLine(); breadcrumb.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        breadcrumb.setOnClickListener(v->choose(index));
        breadcrumb.setContentDescription("当前目录："+path+"，点击选择目录");
        header.addView(breadcrumb, new LinearLayout.LayoutParams(0,-2,1));
        icon(header,c,R.drawable.ic_files_search,"搜索当前目录",()->search(index));
        icon(header,c,R.drawable.ic_files_swap,"交换上下屏目录",this::swapDirectories);
        ImageButton more=icon(header,c,R.drawable.ic_files_more,"更多操作",()->{});
        more.setOnClickListener(v->menu(index,more));
        box.addView(header);
        ScrollView scroll=new ScrollView(c); p.list=column(c); scroll.addView(p.list); box.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout footer=new LinearLayout(c); footer.setGravity(Gravity.CENTER_VERTICAL);
        p.status=label(c,"",11); p.status.setSingleLine(); p.status.setEllipsize(TextUtils.TruncateAt.END);
        footer.addView(p.status,new LinearLayout.LayoutParams(0,-2,1));
        icon(footer,c,R.drawable.ic_files_copy,"复制到另一屏",()->transfer(index,false));
        icon(footer,c,R.drawable.ic_files_move,"移动到另一屏",()->confirmMove(index));
        icon(footer,c,R.drawable.ic_files_new_folder,"新建文件夹",()->nameDialog(index,false));
        icon(footer,c,R.drawable.ic_files_delete,"删除所选项目",()->delete(index));
        box.addView(footer);
        load(index); return box;
    }
    private ImageButton icon(LinearLayout row,Context c,int resource,String name,Runnable action) {
        ImageButton button=new ImageButton(c);
        button.setImageResource(resource);
        button.setContentDescription(name); button.setTooltipText(name);
        button.setBackground(key(c,"",()->{}).getBackground());
        button.setElevation(BrowserDeck.dp(c,2));
        button.setOnClickListener(v->action.run());
        int side=BrowserDeck.dp(c,44);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(side,side); lp.setMargins(2,2,2,2);
        button.setPadding(side/4,side/4,side/4,side/4); row.addView(button,lp); return button;
    }
    private Context dialogContext() {
        return new ContextThemeWrapper(this,dark?android.R.style.Theme_Material_Dialog_Alert:android.R.style.Theme_Material_Light_Dialog_Alert);
    }
    private void search(int i) {
        EditText input=new EditText(dialogContext()); input.setSingleLine(); input.setText(panes[i].query);
        new AlertDialog.Builder(dialogContext()).setTitle("搜索当前目录").setView(input)
            .setNegativeButton("取消",null).setNeutralButton("清除",(d,w)->{panes[i].query="";render(i);})
            .setPositiveButton("搜索",(d,w)->{panes[i].query=input.getText().toString().trim();render(i);}).show();
    }
    private void menu(int i,View anchor) {
        Pane pane = panes[i];
        ArrayList<PearlMenu.Item> items = new ArrayList<>();
        items.add(new PearlMenu.Item("选择目录", R.drawable.ic_files_folder, false, () -> choose(i)));
        items.add(new PearlMenu.Item("刷新", R.drawable.ic_reload, false, () -> load(i)));
        String[] sorts = {"按名称排序", "按大小排序", "按修改时间排序"};
        for (int index = 0; index < sorts.length; index++) {
            int sort = index;
            int icon = pane.sort == sort ? R.drawable.ic_choice_selected : R.drawable.ic_choice;
            items.add(new PearlMenu.Item(sorts[sort], icon, sort == 0, () -> {
                pane.sort = sort;
                render(i);
            }));
        }
        items.add(new PearlMenu.Item("全选可见项目", R.drawable.ic_choice_selected, true, () -> {
            for (Entry entry : visible(pane)) pane.checked.put(entry.uri, entry);
            render(i);
        }));
        items.add(new PearlMenu.Item("取消选择", R.drawable.ic_close_tab, false, () -> {
            pane.checked.clear();
            pane.selected = null;
            render(i);
        }));
        items.add(new PearlMenu.Item("重命名", R.drawable.ic_files_document, false, () -> nameDialog(i, true)));
        items.add(new PearlMenu.Item("文件详情", R.drawable.ic_files_search, false, () -> details(i)));
        items.add(new PearlMenu.Item("分享所选文件", R.drawable.ic_files_move, false, () -> share(i)));
        items.add(new PearlMenu.Item(pane.hidden ? "隐藏点开头文件" : "显示点开头文件",
                R.drawable.ic_files_more, true, () -> { pane.hidden = !pane.hidden; render(i); }));
        items.add(new PearlMenu.Item(dark ? "切换浅色模式" : "切换暗色模式", R.drawable.ic_settings, false, () -> {
            dark = !dark;
            getSharedPreferences("files", 0).edit().putBoolean("dark", dark).apply();
            rebuild(secondary);
        }));
        items.add(new PearlMenu.Item(StorageAccess.granted() ? "所有文件访问权限（已开启）" : "开启所有文件访问权限",
                R.drawable.ic_files_folder, false, this::requestAllFiles));
        PearlMenu.show(anchor, dark, items);
    }
    private void swapDirectories() {
        if (busy) { toast("请等待文件操作完成后交换目录"); return; }
        Pane upper = panes[0], lower = panes[1];
        // Invalidate pending listings before changing their destination pane.
        upper.generation++;
        lower.generation++;
        Uri tree = upper.tree;
        upper.tree = lower.tree;
        lower.tree = tree;
        ArrayList<Uri> path = new ArrayList<>(upper.path);
        upper.path.clear(); upper.path.addAll(lower.path);
        lower.path.clear(); lower.path.addAll(path);
        ArrayList<String> names = new ArrayList<>(upper.names);
        upper.names.clear(); upper.names.addAll(lower.names);
        lower.names.clear(); lower.names.addAll(names);
        upper.selected = null;
        lower.selected = null;
        upper.checked.clear(); lower.checked.clear();
        upper.query=""; lower.query="";
        android.content.SharedPreferences.Editor preferences = getSharedPreferences("files", 0).edit();
        for (int i = 0; i < panes.length; i++) {
            if (panes[i].tree == null) preferences.remove("tree" + i);
            else preferences.putString("tree" + i, panes[i].tree.toString());
        }
        preferences.apply();
        rebuild(secondary);
        toast("已交换上下屏目录");
    }
    private void choose(int i) {
        if(busy) { toast("请等待文件操作完成"); return; }
        if(!StorageAccess.granted()) {chooseTree(i);return;}
        List<File> roots=StorageAccess.roots(this);
        String[] labels=new String[roots.size()+1];
        for(int j=0;j<roots.size();j++) labels[j]=(j==0?"内部存储":"存储卷 "+roots.get(j).getName())+" · "+roots.get(j).getPath();
        labels[roots.size()]="使用系统目录授权（SAF）";
        new AlertDialog.Builder(dialogContext()).setTitle("选择存储位置").setItems(labels,(d,which)->{
            if(which==roots.size())chooseTree(i);else{setLocalRoot(i,roots.get(which));rebuild(secondary);}
        }).setNegativeButton("取消",null).show();
    }
    private void requestAllFiles() {
        if(busy){toast("请等待文件操作完成");return;}
        if(android.os.Build.VERSION.SDK_INT<30){toast("此系统请使用目录授权");return;}
        try {startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,Uri.parse("package:"+getPackageName())));}
        catch(ActivityNotFoundException missing) {
            try{startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));}
            catch(ActivityNotFoundException absent){toast("系统未提供此设置，请继续使用目录授权");}
        }
    }
    private void setLocalRoot(int i,File directory) {
        Pane p=panes[i];p.tree=Uri.fromFile(directory);p.path.clear();p.path.add(p.tree);
        p.names.clear();p.names.add(directory.equals(android.os.Environment.getExternalStorageDirectory())?"内部存储":"存储卷 "+directory.getName());
        p.checked.clear();p.selected=null;p.query="";
        getSharedPreferences("files",0).edit().putString("tree"+i,p.tree.toString()).apply();
    }
    private void chooseTree(int i) {
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(intent,40+i);
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request<40||request>41||result!=RESULT_OK||data==null||data.getData()==null) return;
        try {
            Uri tree=data.getData();
            int grants = 0;
            if ((data.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0) grants |= Intent.FLAG_GRANT_READ_URI_PERMISSION;
            if ((data.getFlags() & Intent.FLAG_GRANT_WRITE_URI_PERMISSION) != 0) grants |= Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
            getContentResolver().takePersistableUriPermission(tree, grants);
            Pane p=panes[request-40]; p.tree=tree; p.selected=null; p.checked.clear();p.query="";p.path.clear(); p.names.clear();
            p.path.add(DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree))); p.names.add("授权目录");
            getSharedPreferences("files",0).edit().putString("tree"+(request-40),tree.toString()).apply(); rebuild(secondary);
        } catch(Exception e) { toast("无法保存目录权限："+e.getMessage()); }
    }
    private List<Entry> children(Uri tree,Uri parent) throws Exception {
        ArrayList<Entry> entries=new ArrayList<>();
        if(local(parent)) {
            for(File file:localFiles().children(new File(parent.getPath()))) {
                Entry e=new Entry();e.uri=Uri.fromFile(file);e.name=file.getName();e.size=file.length();e.modified=file.lastModified();
                String extension=android.webkit.MimeTypeMap.getFileExtensionFromUrl(Uri.fromFile(file).toString()).toLowerCase(Locale.ROOT);
                e.mime=file.isDirectory()?DIR:android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
                if(e.mime==null)e.mime="application/octet-stream";entries.add(e);
            }return entries;
        }
        Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,DocumentsContract.getDocumentId(parent));
        try(Cursor cursor=getContentResolver().query(children,new String[]{"document_id","_display_name","mime_type","_size","last_modified"},null,null,null)) {
            if(cursor==null) throw new IOException("目录不可用");
            while(cursor.moveToNext()) {
                Entry e=new Entry(); e.uri=DocumentsContract.buildDocumentUriUsingTree(tree,cursor.getString(0)); e.name=cursor.getString(1); e.mime=cursor.getString(2); e.size=cursor.getLong(3);e.modified=cursor.getLong(4); entries.add(e);
            }
        }
        entries.sort(Comparator.comparing((Entry e)->!e.directory()).thenComparing(e->e.name,String.CASE_INSENSITIVE_ORDER)); return entries;
    }
    private void load(int i) {
        Pane p=panes[i]; int generation=++p.generation;
        if(p.list==null) return;
        p.list.removeAllViews(); p.status.setText(p.tree==null?"通过系统选择器授权内部存储或 SD 卡目录":"正在读取…");
        p.entries.clear();
        if(p.tree==null) return;
        Uri tree=p.tree, current=p.current();
        worker.execute(()->{
            try { List<Entry> entries=children(tree,current);
                runOnUiThread(()->{ if(isDestroyed()||generation!=p.generation) return;
                    p.entries.clear();p.entries.addAll(entries);
                    HashSet<Uri> available=new HashSet<>();for(Entry e:entries)available.add(e.uri);
                    p.checked.keySet().retainAll(available);render(i);
                });
            } catch(Exception e) { runOnUiThread(()->{ if(generation==p.generation&&!isDestroyed()) p.status.setText("读取失败："+e.getMessage()); }); }
        });
    }
    private List<Entry> visible(Pane p) {
        ArrayList<Entry> result=new ArrayList<>();
        for(Entry e:p.entries)if((p.hidden||!e.name.startsWith("."))&&e.name.toLowerCase(Locale.ROOT).contains(p.query.toLowerCase(Locale.ROOT)))result.add(e);
        Comparator<Entry> order=p.sort==1?Comparator.comparingLong((Entry e)->e.size).reversed():p.sort==2?Comparator.comparingLong((Entry e)->e.modified).reversed():Comparator.comparing(e->e.name,String.CASE_INSENSITIVE_ORDER);
        result.sort(Comparator.comparing((Entry e)->!e.directory()).thenComparing(order).thenComparing(e->e.name,String.CASE_INSENSITIVE_ORDER));return result;
    }
    private void render(int i) {
        Pane p=panes[i]; if(p.list==null)return;p.list.removeAllViews();
        List<Entry> entries=visible(p);Context c=p.list.getContext();
        p.selected=p.checked.size()==1?p.checked.values().iterator().next():null;
        p.status.setText(busy?"正在处理…":p.tree==null?"点击路径授权目录":p.checked.isEmpty()?entries.size()+" 个项目"+(p.query.isEmpty()?"":" · 搜索中"):"已选 "+p.checked.size()+" 项");
        for(Entry e:entries) {
            LinearLayout line=new LinearLayout(c);line.setGravity(Gravity.CENTER_VERTICAL);
            CheckBox check=new CheckBox(c);check.setButtonTintList(android.content.res.ColorStateList.valueOf(dark?0xff83c5d3:0xff458d9c));check.setChecked(p.checked.containsKey(e.uri));check.setContentDescription("选择 "+e.name);
            check.setOnCheckedChangeListener((button,on)->{if(on)p.checked.put(e.uri,e);else p.checked.remove(e.uri);render(i);});
            line.addView(check,new LinearLayout.LayoutParams(BrowserDeck.dp(c,44),BrowserDeck.dp(c,44)));
            Button row=key(c,e.name+(!e.directory()?"   "+android.text.format.Formatter.formatFileSize(c,e.size):""),()->{
                active=i;
                if(!p.checked.isEmpty()){if(p.checked.containsKey(e.uri))p.checked.remove(e.uri);else p.checked.put(e.uri,e);render(i);}
                else if(e.directory()){p.query="";p.path.add(e.uri);p.names.add(e.name);rebuild(secondary);}else open(e);
            });
            row.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);row.setSingleLine();row.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            android.graphics.drawable.Drawable fileIcon=c.getDrawable(e.directory()?R.drawable.ic_files_folder:e.mime!=null&&e.mime.startsWith("image/")?R.drawable.ic_files_image:R.drawable.ic_files_document);
            int iconSize=BrowserDeck.dp(c,24);fileIcon.setBounds(0,0,iconSize,iconSize);
            row.setCompoundDrawablesRelative(fileIcon,null,null,null);row.setCompoundDrawablePadding(BrowserDeck.dp(c,10));
            row.setPadding(BrowserDeck.dp(c,10),0,BrowserDeck.dp(c,10),0);
            row.setOnLongClickListener(v->{if(p.checked.containsKey(e.uri))p.checked.remove(e.uri);else p.checked.put(e.uri,e);render(i);return true;});
            if(p.checked.containsKey(e.uri))row.setTextColor(dark?0xff91e1ec:0xff216573);
            line.addView(row,new LinearLayout.LayoutParams(0,BrowserDeck.dp(c,44),1));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,2,0,2);p.list.addView(line,lp);
        }
        if(entries.isEmpty()&&p.tree!=null)p.list.addView(label(c,p.query.isEmpty()?"此目录没有可见项目":"没有匹配文件",13));
    }
    private void up(int i) { Pane p=panes[i]; active=i; if(p.path.size()>1) {p.checked.clear();p.query=""; p.path.remove(p.path.size()-1); p.names.remove(p.names.size()-1); rebuild(secondary); } }
    @Override public void onBackPressed() { if(panes[active].path.size()>1) up(active); else super.onBackPressed(); }
    private void open(Entry e) {
        try {Uri shared=shareUri(e.uri); Intent intent=new Intent(Intent.ACTION_VIEW).setDataAndType(shared,e.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); intent.setClipData(ClipData.newRawUri(e.name,shared)); startActivity(intent); }
        catch(ActivityNotFoundException ex) { toast("没有可打开此类型文件的应用；可长按后复制"); }
        catch(IOException error){toast(error.getMessage());}
    }
    private interface Task { void run() throws Exception; }
    private void operation(Task task) {
        if(busy) { toast("请等待文件操作完成"); return; } busy=true;
        for(Pane p:panes) if(p.status!=null) p.status.setText("正在处理，请稍候…");
        worker.execute(()->{ String error=null; try { task.run(); } catch(Exception e) { error=e.getMessage(); }
            String message=error; runOnUiThread(()->{ busy=false; if(!isDestroyed()) { rebuild(secondary); toast(message==null?"操作完成":"操作失败："+message); } }); });
    }
    private void nameDialog(int i,boolean rename) {
        Pane p=panes[i]; Entry selected=p.selected; Uri parent=p.current();
        if(parent==null || (rename&&selected==null)) { toast(rename?"请先长按选择项目":"请先选择目录"); return; }
        EditText input=new EditText(dialogContext()); input.setSingleLine(); if(rename) input.setText(selected.name);
        AlertDialog dialog=new AlertDialog.Builder(dialogContext()).setTitle(rename?"重命名":"新建文件夹").setView(input).setNegativeButton("取消",null).setPositiveButton("确定",null).create();
        dialog.setOnShowListener(d->dialog.getButton(-1).setOnClickListener(v->{
            String name=input.getText().toString().trim();
            if(name.isEmpty()||name.contains("/")||name.equals(".")||name.equals("..")) { input.setError("请输入有效名称"); return; }
            dialog.dismiss(); Uri tree=p.tree;
            operation(()->{ for(Entry e:children(tree,parent)) if(e.name.equals(name)) throw new IOException("已存在同名项目");
                Uri result=rename?renameEntry(selected.uri,name):createEntry(parent,DIR,name);
                if(result==null) throw new IOException("存储提供方拒绝了操作"); });
        })); dialog.show();
    }
    private void delete(int i) {
        ArrayList<Entry> entries=new ArrayList<>(panes[i].checked.values());if(entries.isEmpty()){toast("请先选择项目");return;}
        new AlertDialog.Builder(dialogContext()).setTitle("删除 "+entries.size()+" 个项目？").setMessage("包含选中文件夹内的全部内容，删除后无法撤销。")
            .setNegativeButton("取消",null).setPositiveButton("删除",(d,w)->operation(()->{
                int done=0;try{for(Entry e:entries){if(!deleteEntry(e.uri))throw new IOException(e.name+" 删除失败");done++;}}
                catch(Exception failure){throw new IOException("已删除 "+done+" 项；"+failure.getMessage(),failure);}
            })).show();
    }
    private void confirmMove(int i) {
        int count=panes[i].checked.size();if(count==0){toast("请先选择项目");return;}
        new AlertDialog.Builder(dialogContext()).setTitle("移动 "+count+" 个项目到另一屏？")
            .setMessage("每项完整复制成功后才删除对应源项目。遇到错误即停止，已完成的项目会保留。")
            .setNegativeButton("取消",null).setPositiveButton("移动",(d,w)->transfer(i,true)).show();
    }
    private void transfer(int i,boolean move) {
        ArrayList<Entry> entries=new ArrayList<>(panes[i].checked.values());
        Pane target=panes[1-i];Uri parent=target.current(),tree=target.tree,sourceTree=panes[i].tree;
        if(entries.isEmpty()||parent==null){toast("请选择项目，并在另一屏选择目标目录");return;}
        operation(()->{
            HashSet<String> existing=new HashSet<>();for(Entry e:children(tree,parent))existing.add(e.name);
            for(Entry e:entries){
                if(existing.contains(e.name))throw new IOException("目标已存在："+e.name+"，未覆盖");
                if(e.directory()&&local(e.uri)!=local(parent))throw new IOException("复制文件夹时，请让两屏都使用直接存储模式或都使用目录授权模式");
                if(e.directory()&&local(e.uri)) {
                    File source=localFiles().check(new File(e.uri.getPath()));File destination=localFiles().check(new File(parent.getPath()));
                    if(destination.toPath().startsWith(source.toPath()))throw new IOException("不能复制或移动文件夹到自身或其子目录");
                }
                if(e.directory()&&!local(e.uri)&&Objects.equals(e.uri.getAuthority(),parent.getAuthority())) {
                    if(android.os.Build.VERSION.SDK_INT<29)throw new IOException("Android 9 不支持验证文件夹目标位置，请使用 Android 10 或更高版本");
                    if(DocumentsContract.getDocumentId(e.uri).equals(DocumentsContract.getDocumentId(parent))||DocumentsContract.isChildDocument(getContentResolver(),e.uri,parent))
                        throw new IOException("不能复制或移动文件夹到自身或其子目录");
                }
            }
            int done=0;
            try { for(Entry e:entries) {
                copyEntry(sourceTree,e,parent,0);
                if(move&&!deleteEntry(e.uri))throw new IOException("已复制但源项目未删除："+e.name);
                done++;
            }}catch(Exception failure){throw new IOException("已完成 "+done+" 项；"+failure.getMessage(),failure);}
        });
    }
    private void copyEntry(Uri sourceTree,Entry e,Uri parent,int depth) throws Exception {
        if(depth>64)throw new IOException("文件夹层级过深");
        Uri dest=createEntry(parent,e.mime,e.name);
        if(dest==null)throw new IOException("无法创建："+e.name);
        try {
            if(e.directory()){
                for(Entry child:children(sourceTree,e.uri))copyEntry(sourceTree,child,dest,depth+1);
                return;
            }
            try(InputStream in=input(e.uri); OutputStream out=output(dest)) {
                if(in==null||out==null) throw new IOException("无法打开文件");
                byte[] buffer=new byte[128*1024]; int count; long copied=0;
                while((count=in.read(buffer))!=-1) {out.write(buffer,0,count);copied+=count;}
                if(e.size>0&&copied!=e.size)throw new IOException("源文件大小发生变化或读取不完整："+e.name);
            }
        } catch(Exception failure) {
            try {if(!deleteEntry(dest))throw new IOException("无法清理未完成的目标项目");}
            catch(Exception cleanup){throw new IOException(failure.getMessage()+"；目标可能有未完成的副本："+e.name,failure);}
            throw failure;
        }
    }
    private void details(int i) {
        Entry e=panes[i].selected;if(e==null){toast("请选择一个项目查看详情");return;}
        String modified=e.modified==0?"未知":java.text.DateFormat.getDateTimeInstance().format(new Date(e.modified));
        new AlertDialog.Builder(dialogContext()).setTitle(e.name).setMessage("类型："+e.mime+"\n大小："+(e.directory()?"文件夹（未统计）":android.text.format.Formatter.formatFileSize(this,e.size))+"\n修改时间："+modified+"\n位置："+TextUtils.join(" / ",panes[i].names)+"\nURI："+e.uri).setPositiveButton("关闭",null).show();
    }
    private void share(int i) {
        ArrayList<Uri> uris=new ArrayList<>();for(Entry e:panes[i].checked.values()){if(e.directory()){toast("请选择文件分享，暂不支持文件夹");return;}try{uris.add(shareUri(e.uri));}catch(IOException error){toast(error.getMessage());return;}}
        if(uris.isEmpty()){toast("请先选择文件");return;}
        Intent intent=new Intent(uris.size()==1?Intent.ACTION_SEND:Intent.ACTION_SEND_MULTIPLE).setType("*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if(uris.size()==1)intent.putExtra(Intent.EXTRA_STREAM,uris.get(0));else intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM,uris);
        ClipData clip=ClipData.newRawUri("文件",uris.get(0));for(int j=1;j<uris.size();j++)clip.addItem(new ClipData.Item(uris.get(j)));intent.setClipData(clip);
        try{startActivity(Intent.createChooser(intent,"分享文件"));}catch(ActivityNotFoundException failure){toast("没有可接收文件的应用");}
    }
    private void toast(String message) { Toast.makeText(this,message,Toast.LENGTH_LONG).show(); }
    private static boolean local(Uri uri) {return uri!=null&&"file".equals(uri.getScheme());}
    private LocalFileAccess localFiles() throws IOException {
        if(!StorageAccess.granted())throw new IOException("请在更多菜单中开启所有文件访问权限，或选择系统目录授权");
        return new LocalFileAccess(StorageAccess.roots(this));
    }
    private Uri createEntry(Uri parent,String mime,String name) throws Exception {
        return local(parent)?Uri.fromFile(localFiles().create(new File(parent.getPath()),name,DIR.equals(mime))):DocumentsContract.createDocument(getContentResolver(),parent,mime,name);
    }
    private Uri renameEntry(Uri uri,String name) throws Exception {
        return local(uri)?Uri.fromFile(localFiles().rename(new File(uri.getPath()),name)):DocumentsContract.renameDocument(getContentResolver(),uri,name);
    }
    private boolean deleteEntry(Uri uri) throws Exception {
        if(!local(uri))return DocumentsContract.deleteDocument(getContentResolver(),uri);
        localFiles().delete(new File(uri.getPath()));return true;
    }
    private InputStream input(Uri uri) throws Exception {
        return local(uri)?new FileInputStream(localFiles().check(new File(uri.getPath()))):getContentResolver().openInputStream(uri);
    }
    private OutputStream output(Uri uri) throws Exception {
        return local(uri)?new FileOutputStream(localFiles().editable(new File(uri.getPath()))):getContentResolver().openOutputStream(uri,"w");
    }
    private Uri shareUri(Uri uri) throws IOException {
        if(!local(uri))return uri;
        return FileShareProvider.uri(this,localFiles().check(new File(uri.getPath())));
    }
}
