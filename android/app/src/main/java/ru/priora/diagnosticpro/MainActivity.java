package ru.priora.diagnosticpro;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.*;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

public class MainActivity extends Activity {
    private static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private BluetoothSocket socket; private InputStream in; private OutputStream out;
    private Spinner deviceSpinner; private TextView status, output; private EditText command;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private List<BluetoothDevice> paired = new ArrayList<>();

    @Override public void onCreate(Bundle state) {
        super.onCreate(state); buildUi();
        if (Build.VERSION.SDK_INT >= 31 && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, 10);
        refreshDevices();
    }
    private TextView text(String s,int size) { TextView t=new TextView(this); t.setText(s); t.setTextSize(size); t.setPadding(0,10,0,10); return t; }
    private void buildUi() {
        ScrollView scroll=new ScrollView(this); LinearLayout root=new LinearLayout(this); root.setOrientation(1); root.setPadding(24,24,24,24); scroll.addView(root);
        root.addView(text("Priora Diagnostic PRO",26));
        root.addView(text("Простая диагностика LADA Priora через Bluetooth-адаптер ELM327. Подключите адаптер к диагностическому разъёму автомобиля.",16));
        root.addView(text("КАК НАЧАТЬ\n1. Вставьте ELM327 в диагностический разъём автомобиля.\n2. Включите зажигание (двигатель можно не запускать для чтения ошибок).\n3. В настройках Bluetooth телефона найдите адаптер и выполните сопряжение. Обычно PIN: 1234 или 0000.\n4. Выберите адаптер ниже и нажмите «Подключиться».\n5. Выберите нужную проверку.",15));
        status=text("Статус: адаптер не подключён",16); root.addView(status);
        deviceSpinner=new Spinner(this); root.addView(deviceSpinner);
        button(root,"Обновить список Bluetooth",v->refreshDevices());
        button(root,"Подключиться к выбранному адаптеру",v->connectSelected());
        root.addView(text("ПРОВЕРКИ",20));
        root.addView(text("Нажмите кнопку. Результат и ответ блока управления появятся внизу. Если видите NO DATA, проверьте зажигание, подключение и совместимость адаптера.",14));
        button(root,"Проверить связь с адаптером и ЭБУ",v->runCommand("ATI\nAT@1\n0100"));
        button(root,"Прочитать сохранённые ошибки двигателя",v->runCommand("03"));
        button(root,"Прочитать ожидающие ошибки",v->runCommand("07"));
        button(root,"Стереть ошибки двигателя",v->new AlertDialog.Builder(this).setTitle("Стереть коды ошибок?").setMessage("Команда очистит диагностические коды и может сбросить данные готовности мониторов. Сначала сохраните и запишите ошибки. Продолжить?").setNegativeButton("Отмена",null).setPositiveButton("Стереть", (d,w)->runCommand("04")).show());
        button(root,"Показать текущие параметры (Live Data)",v->runCommand("0105\n010C\n010D\n0111\n0104\n010F\n0110"));
        root.addView(text("РУЧНАЯ OBD-КОМАНДА",18));
        root.addView(text("Для опытных пользователей. Введите команду без пробелов, например 010C (обороты двигателя).",14));
        LinearLayout row=new LinearLayout(this); command=new EditText(this); command.setSingleLine(true); command.setHint("Например: 010C"); row.addView(command,new LinearLayout.LayoutParams(0,-2,1));
        Button send=new Button(this); send.setText("Отправить"); send.setOnClickListener(v->runCommand(command.getText().toString())); row.addView(send); root.addView(row);
        root.addView(text("РЕЗУЛЬТАТ И РАСШИФРОВКА",18));
        output=text("Здесь будут отображаться ответы адаптера и доступные расшифрованные параметры.",14); root.addView(output);
        root.addView(text("Важно: приложение использует стандартные OBD-II команды двигателя. Оно не гарантирует чтение всех блоков LADA Priora (ABS, подушки, кузовные системы) и не заменяет профессиональную диагностику.",13));
        setContentView(scroll);
    }
    private void button(LinearLayout root,String title,View.OnClickListener l){Button b=new Button(this);b.setText(title);b.setOnClickListener(l);root.addView(b);}
    private void refreshDevices(){
        BluetoothAdapter a=BluetoothAdapter.getDefaultAdapter(); if(a==null){status.setText("На телефоне нет Bluetooth");return;}
        if(Build.VERSION.SDK_INT>=31&&checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT},10);return;}
        paired=new ArrayList<>(a.getBondedDevices()); List<String> names=new ArrayList<>();
        for(BluetoothDevice d:paired)names.add((d.getName()==null?"Bluetooth-адаптер":d.getName())+" — "+d.getAddress());
        if(names.isEmpty())names.add("Нет сопряжённых устройств — сначала подключите ELM327 в настройках Bluetooth телефона");
        deviceSpinner.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,names));
    }
    private void connectSelected(){
        if(paired.isEmpty()){status.setText("Сначала выполните сопряжение ELM327 в настройках Bluetooth телефона.");return;}
        BluetoothDevice d=paired.get(deviceSpinner.getSelectedItemPosition()); status.setText("Подключаемся…");
        worker.execute(()->{try{BluetoothAdapter.getDefaultAdapter().cancelDiscovery();BluetoothSocket s=d.createRfcommSocketToServiceRecord(SPP);s.connect();socket=s;in=s.getInputStream();out=s.getOutputStream();String init=sendRaw("ATZ\nATE0\nATL0\nATS0\nATH0\nATSP0\n0100");runOnUiThread(()->{status.setText("Подключено к "+d.getName());output.setText("Адаптер готов. Ответ при проверке связи:\n"+init);});}catch(Exception e){runOnUiThread(()->status.setText("Не удалось подключиться. Проверьте сопряжение и питание адаптера."));}});
    }
    private void runCommand(String cmd){
        if(socket==null||!socket.isConnected()){status.setText("Сначала подключитесь к ELM327");return;}
        worker.execute(()->{try{String response=sendRaw(cmd);runOnUiThread(()->output.setText("Команда: "+cmd+"\nОтвет адаптера:\n"+response+"\n"+decode(cmd,response)));}catch(Exception e){runOnUiThread(()->status.setText("Нет ответа. Проверьте соединение и включённое зажигание."));}});
    }
    private String sendRaw(String commands)throws Exception{
        StringBuilder all=new StringBuilder();for(String c:commands.split("\\n")){c=c.trim();if(c.isEmpty())continue;out.write((c+"\r").getBytes("US-ASCII"));out.flush();ByteArrayOutputStream buf=new ByteArrayOutputStream();long end=System.currentTimeMillis()+2500;while(System.currentTimeMillis()<end){if(in.available()>0){int b=in.read();if(b=='>')break;if(b>=0)buf.write(b);}else Thread.sleep(30);}all.append(c).append(" → ").append(buf.toString("US-ASCII").trim()).append("\n");}return all.toString();
    }
    private String decode(String cmd,String raw){
        String hex=raw.replaceAll("[^0-9A-Fa-f]","").toUpperCase(Locale.US);StringBuilder b=new StringBuilder("\nПОНЯТНЫЕ ПАРАМЕТРЫ (если ЭБУ их поддерживает):\n");
        try{if(cmd.contains("0105")){int i=hex.indexOf("4105");if(i>=0&&hex.length()>i+6)b.append("Температура охлаждающей жидкости: ").append(Integer.parseInt(hex.substring(i+4,i+6),16)-40).append(" °C\n");}
        if(cmd.contains("010C")){int i=hex.indexOf("410C");if(i>=0&&hex.length()>i+8)b.append("Обороты двигателя: ").append(Integer.parseInt(hex.substring(i+4,i+8),16)/4).append(" об/мин\n");}
        if(cmd.contains("010D")){int i=hex.indexOf("410D");if(i>=0&&hex.length()>i+6)b.append("Скорость автомобиля: ").append(Integer.parseInt(hex.substring(i+4,i+6),16)).append(" км/ч\n");}
        if(cmd.contains("0111")){int i=hex.indexOf("4111");if(i>=0&&hex.length()>i+6)b.append("Положение дросселя: ").append(Integer.parseInt(hex.substring(i+4,i+6),16)*100/255).append("%\n");}}catch(Exception ignored){}
        b.append("\nЕсли расшифровки нет, ЭБУ мог не поддержать PID. Ответ адаптера сохранён выше.");return b.toString();
    }
    @Override protected void onDestroy(){super.onDestroy();worker.shutdownNow();try{if(socket!=null)socket.close();}catch(Exception ignored){}}
}
