package pl.mateusz.helios;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.*;

public final class AlphaActivity extends Activity {
    private EditText key,model;
    private Spinner wake;
    private CheckBox timed;
    private TextView status;
    private String pending;
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        ScrollView scroll=new ScrollView(this);
        LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setPadding(16,12,16,12);scroll.addView(l);
        TextView title=new TextView(this);title.setText("Friday · Alpha 0.1");title.setTextSize(24);l.addView(title);
        status=new TextView(this);l.addView(status);
        key=new EditText(this);key.setSingleLine();key.setHint("Chiave API Gemini");key.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);key.setText(AlphaPrefs.key(this));l.addView(key);
        model=new EditText(this);model.setSingleLine();model.setHint("Modello Gemini Live");model.setText(AlphaPrefs.model(this));l.addView(model);
        wake=new Spinner(this);wake.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"Hey Friday","Okay Nabu (fallback)"}));wake.setSelection("nabu".equals(AlphaPrefs.wake(this))?1:0);l.addView(wake);
        timed=new CheckBox(this);timed.setText("Sveglie e timer sperimentali (possibili crash UI Google)");timed.setChecked(AlphaPrefs.timed(this));l.addView(timed);
        LinearLayout row=new LinearLayout(this);l.addView(row);
        button(row,"Avvia",v->start("start"));button(row,"Parla ora",v->start("talk"));button(row,"Ferma",v->{stopService(new Intent(this,AlphaVoiceService.class));status.setText("Arresto richiesto");});
        LinearLayout other=new LinearLayout(this);l.addView(other);
        button(other,"Orologio Google",v->home());button(other,"Aggiorna stato",v->refresh());
        TextView help=new TextView(this);help.setText("Avvia → torna al quadrante Google. Pronuncia la wake word. Parla ora avvia senza wake word. Ok Google resta attivo. Non usare il bridge sperimentale come unica sveglia.");l.addView(help);
        setContentView(scroll);refresh();
    }
    private void button(LinearLayout row,String name,View.OnClickListener action){Button b=new Button(this);b.setText(name);b.setAllCaps(false);b.setOnClickListener(action);row.addView(b,new LinearLayout.LayoutParams(0,-2,1));}
    @Override protected void onResume(){super.onResume();if(status!=null)refresh();}
    private void refresh(){status.setText(AlphaVoiceService.running?AlphaVoiceService.status:"Assistente fermo");}
    private void home(){try{startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));}catch(Exception e){finish();}}
    private void start(String action){
        String k=key.getText().toString().trim(),m=model.getText().toString().trim();
        if(k.isEmpty()||!GeminiProtocol.validModel(m)){status.setText("Inserisci chiave API e modello Live valido.");return;}
        if(timed.isChecked()&&!AlphaPrefs.timed(this)){
            new AlertDialog.Builder(this).setTitle("Bridge sperimentale").setMessage("Sveglie e timer usano un callback non ancora validato. Il launcher Google ha avuto crash durante i test. Abilita solo per prove, non per sveglie importanti.").setNegativeButton("Annulla",null).setPositiveButton("Abilita",(d,w)->saveAndStart(action)).show();
        }else saveAndStart(action);
    }
    private void saveAndStart(String action){
        AlphaPrefs.get(this).edit().putString("key",key.getText().toString().trim()).putString("model",model.getText().toString().trim()).putString("wake",wake.getSelectedItemPosition()==0?"friday":"nabu").putBoolean("timed",timed.isChecked()).apply();
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){pending=action;requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},1);return;}
        dispatch(action);
    }
    private void dispatch(String action){startForegroundService(new Intent(this,AlphaVoiceService.class).setAction(action));status.setText("Avvio richiesto");home();}
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants){super.onRequestPermissionsResult(request,permissions,grants);if(request==1&&grants.length>0&&grants[0]==PackageManager.PERMISSION_GRANTED&&pending!=null){String a=pending;pending=null;dispatch(a);}else status.setText("Permesso microfono necessario");}
}
