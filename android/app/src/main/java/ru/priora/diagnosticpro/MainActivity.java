package ru.priora.diagnosticpro;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.*;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

public class MainActivity extends Activity {
    private static final UUID SPP=UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private BluetoothSocket socket; private InputStream in; private OutputStream out;
    private Spinner devices; private TextView status,result; private String report=""; private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private List<BluetoothDevice> paired=new ArrayList<>();
    public void onCreate(Bundle b){super.onCreate(b);ui();if(Build.VERSION.SDK_INT>=31&&checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT},10);refresh();}
    private TextView label(String s,int z){TextView t=new TextView(this);t.setText(s);t.setTextSize(z);t.setPadding(0,12,0,12);return t;}
    private void btn(LinearLayout l,String s,View.OnClickListener c){Button b=new Button(this);b.setText(s);b.setOnClickListener(c);l.addView(b);}
    private void ui(){ScrollView sc=new ScrollView(this);LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setPadding(24,24,24,24);sc.addView(l);
      l.addView(label("Priora Diagnostic PRO",26));l.addView(label("Диагностика двигателя LADA Priora через ELM327 Bluetooth. Включите зажигание и подключитесь к сопряжённому адаптеру.",16));
      status=label("Статус: не подключено",16);l.addView(status);devices=new Spinner(this);l.addView(devices);btn(l,"Обновить Bluetooth",v->refresh());btn(l,"Подключиться к ELM327",v->connect());btn(l,"Автоопределение ЭБУ / протокола",v->identifyEcu());
      l.addView(label("БЫСТРАЯ ДИАГНОСТИКА",20));btn(l,"Проверить связь с ЭБУ",v->run("ATI\nAT@1\n0100"));
      btn(l,"Проверить все ошибки двигателя (сохранённые + ожидающие)",v->run("03\n07"));
      btn(l,"Текущие параметры двигателя (Live Data)",v->run("0105\n010C\n010D\n0111\n0104\n010F\n0110"));
      btn(l,"Стереть ошибки двигателя",v->new AlertDialog.Builder(this).setTitle("Очистить коды?").setMessage("Сначала сохраните отчёт. Команда очистит стандартные OBD ошибки и может сбросить readiness-мониторы.").setNegativeButton("Отмена",null).setPositiveButton("Очистить",(d,w)->run("04")).show());
      btn(l,"Скопировать весь отчёт",v->copyReport());l.addView(label("ОТЧЁТ / РАСШИФРОВКА",18));result=label("Подключитесь и запустите диагностику. Здесь появятся коды, описания и PID.",14);l.addView(result);
      l.addView(label("Примечание: это стандартная OBD-II диагностика двигателя. ABS, airbag, кузовные и другие блоки могут требовать фирменный протокол/оборудование; приложение не имитирует их результаты.",13));setContentView(sc);}
    private void refresh(){try{BluetoothAdapter a=BluetoothAdapter.getDefaultAdapter();if(a==null){status.setText("Bluetooth недоступен");return;}if(Build.VERSION.SDK_INT>=31&&checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT},10);return;}paired=new ArrayList<>(a.getBondedDevices());ArrayList<String> names=new ArrayList<>();for(BluetoothDevice d:paired)names.add((d.getName()==null?"ELM327":d.getName())+" / "+d.getAddress());if(names.isEmpty())names.add("Сопрягите ELM327 в настройках Bluetooth");devices.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,names));}catch(Exception e){status.setText("Не удалось прочитать Bluetooth устройства");}}
    private void connect(){if(paired.isEmpty()){status.setText("Сначала сопрягите ELM327 в системных настройках Bluetooth");return;}BluetoothDevice d=paired.get(devices.getSelectedItemPosition());status.setText("Соединение…");worker.execute(()->{try{BluetoothAdapter.getDefaultAdapter().cancelDiscovery();BluetoothSocket s=d.createRfcommSocketToServiceRecord(SPP);s.connect();socket=s;in=s.getInputStream();out=s.getOutputStream();String init=autoDetectProtocol();runOnUiThread(()->{status.setText("Подключено: "+d.getName()+"; "+(init.contains("ЭБУ отвечает")?"протокол подобран автоматически":"автопоиск завершён, ответа ЭБУ нет"));show("Автонастройка ELM327 и протокола:\n"+init);});}catch(Exception e){runOnUiThread(()->status.setText("Не удалось подключиться: проверьте адаптер, сопряжение и зажигание"));}});}
    private String autoDetectProtocol() throws Exception {
        StringBuilder log=new StringBuilder();
        String setup=send("ATZ\nATE0\nATL0\nATS0\nATH0\nATSP0");
        log.append(setup).append("\n");
        String probe=send("0100");
        log.append("Авто-протокол SP0: ").append(probe).append("\n");
        if(hasEcuReply(probe)) return log.append("ЭБУ отвечает — оставлен автоматический протокол SP0.").toString();
        String[] protocols={"6","7","8","9","A","B","C","3","4","5"};
        String[] names={"CAN 11 bit / 500 кбит","CAN 29 bit / 500 кбит","CAN 11 bit / 250 кбит","CAN 29 bit / 250 кбит","CAN 11 bit / 125 кбит","CAN 29 bit / 125 кбит","CAN user option","ISO 9141-2 (K-Line)","ISO 14230-4 KWP slow init","ISO 14230-4 KWP fast init"};
        for(int i=0;i<protocols.length;i++){
            String test=send("ATSP"+protocols[i]+"\n0100");
            log.append("Проверка ").append(names[i]).append(": ").append(test).append("\n");
            if(hasEcuReply(test)) return log.append("ЭБУ отвечает! Выбран протокол ").append(protocols[i]).append(" — ").append(names[i]).append(".").toString();
        }
        send("ATSP0");
        return log.append("Нет ответа на стандартный запрос 0100. Оставлен SP0; возможен фирменный протокол, неподдерживаемый ЭБУ или адаптер.").toString();
    }
    private void identifyEcu(){
        if(socket==null||!socket.isConnected()){status.setText("Сначала подключитесь к ELM327");return;}
        status.setText("Определение ЭБУ…");
        worker.execute(()->{try{
            String data=send("ATDP\n0902\n0904\n0906\n0100");
            String family="Модель ЭБУ точно не установлена стандартными OBD-запросами.";
            String reportText="Priora Diagnostic PRO — определение ЭБУ\n"+new Date()+"\n"+family+"\n\nПротокол, VIN/Calibration ID/CVN (сырые ответы):\n"+data+"\nРежим 09 может не поддерживаться этим ЭБУ. Для точной модели иногда нужна фирменная диагностика.";
            report=reportText;runOnUiThread(()->{status.setText("Определение завершено");show(reportText);});
        }catch(Exception e){runOnUiThread(()->status.setText("Не удалось выполнить запросы идентификации"));}});
    }
    private boolean hasEcuReply(String s){String h=s.toUpperCase(Locale.US).replaceAll("[^0-9A-F]","");return h.contains("4100")||h.contains("NO DATA")==false && h.matches(".*41[0-9A-F]{2}.*");}\n    private void run(String cmds){if(socket==null||!socket.isConnected()){status.setText("Сначала подключитесь к ELM327");return;}status.setText("Выполняется диагностика…");worker.execute(()->{try{String raw=send(cmds);String decoded=decode(raw);report="Priora Diagnostic PRO — отчёт OBD-II\n"+new Date()+"\n"+raw+"\n"+decoded+"\n";runOnUiThread(()->{status.setText("Диагностика завершена. Отчёт готов");show(report);});}catch(Exception e){runOnUiThread(()->status.setText("Ошибка обмена: проверьте соединение и включённое зажигание"));}});}
    private String send(String commands)throws Exception{StringBuilder all=new StringBuilder();for(String c:commands.split("\n")){c=c.trim();if(c.isEmpty())continue;out.write((c+"\r").getBytes("US-ASCII"));out.flush();ByteArrayOutputStream buf=new ByteArrayOutputStream();long end=System.currentTimeMillis()+4000;while(System.currentTimeMillis()<end){if(in.available()>0){int x=in.read();if(x=='>')break;if(x>=0)buf.write(x);}else Thread.sleep(25);}all.append(c).append(" -> ").append(buf.toString("US-ASCII").trim()).append("\n");}return all.toString();}
    private String decode(String raw){StringBuilder b=new StringBuilder("РАСШИФРОВКА:\\n");String clean=raw.replaceAll("[^0-9A-Fa-f]"," ").toUpperCase(Locale.US);String[] lines=raw.split("\n");boolean dtc=false;for(String line:lines){String hex=line.replaceAll("[^0-9A-Fa-f]","").toUpperCase(Locale.US);if(hex.startsWith("43")||hex.startsWith("47")){dtc=true;String data=hex.substring(2);for(int i=0;i+4<=data.length();i+=4){String code=data.substring(i,i+4);if(code.equals("0000"))continue;String name=dtcName(code);b.append((hex.startsWith("47")?"Ожидающая":"Сохранённая")+" ошибка "+formatDtc(code)+" — "+name+"\n");}}}
      if(!dtc)b.append("В ответах 03/07 коды ошибок не обнаружены либо ЭБУ не вернул данные. Проверьте сырой ответ ниже.\\n");
      try{String h=raw.replaceAll("[^0-9A-Fa-f]","").toUpperCase(Locale.US);int i=h.indexOf("4105");if(i>=0&&h.length()>=i+6)b.append("Температура ОЖ: ").append(Integer.parseInt(h.substring(i+4,i+6),16)-40).append(" °C\\n");i=h.indexOf("410C");if(i>=0&&h.length()>=i+8)b.append("Обороты: ").append(Integer.parseInt(h.substring(i+4,i+8),16)/4).append(" об/мин\\n");i=h.indexOf("410D");if(i>=0&&h.length()>=i+6)b.append("Скорость: ").append(Integer.parseInt(h.substring(i+4,i+6),16)).append(" км/ч\\n");i=h.indexOf("4111");if(i>=0&&h.length()>=i+6)b.append("Дроссель: ").append(Integer.parseInt(h.substring(i+4,i+6),16)*100/255).append("%\\n");}catch(Exception ignored){}
      b.append("\\nСырой ответ адаптера сохранён для проверки. NO DATA/неподдерживаемые PID не означают неисправность.");return b.toString();}
    private String formatDtc(String x){int a=Integer.parseInt(x.substring(0,1),16);char[] p={'P','C','B','U'};String prefix=""+p[a>>2];int n=((a&3)<<2)|Integer.parseInt(x.substring(1,2),16);return prefix+n+x.substring(2);}
    private String dtcName(String x){String code=formatDtc(x);Map<String,String> m=new HashMap<>();m.put("P0100","Неисправность цепи измерения расхода воздуха (MAF)");m.put("P0101","Диапазон/характеристика сигнала MAF");m.put("P0115","Неисправность цепи датчика температуры ОЖ");m.put("P0116","Диапазон/характеристика датчика температуры ОЖ");m.put("P0120","Неисправность цепи датчика положения дросселя");m.put("P0130","Неисправность цепи кислородного датчика");m.put("P0171","Слишком бедная смесь");m.put("P0172","Слишком богатая смесь");m.put("P0300","Случайные/множественные пропуски воспламенения");m.put("P0301","Пропуски воспламенения в цилиндре 1");m.put("P0302","Пропуски воспламенения в цилиндре 2");m.put("P0303","Пропуски воспламенения в цилиндре 3");m.put("P0304","Пропуски воспламенения в цилиндре 4");m.put("P0325","Неисправность цепи датчика детонации");m.put("P0340","Неисправность цепи датчика положения распредвала");m.put("P0420","Низкая эффективность каталитического нейтрализатора");m.put("P0443","Неисправность цепи клапана продувки адсорбера");m.put("P0500","Неисправность сигнала скорости автомобиля");m.put("P0505","Неисправность системы регулирования холостого хода");m.put("P0601","Ошибка контрольной суммы памяти ЭБУ");m.put("P0700","Запрос системы управления трансмиссией");return m.containsKey(code)?m.get(code):"Стандартный код OBD-II; точное описание зависит от производителя и версии ЭБУ";}
    private void show(String s){result.setText(s);}
    private void copyReport(){if(report.trim().isEmpty())report="Отчёт ещё не сформирован. Подключитесь и нажмите «Проверить все ошибки» или «Live Data».";ClipboardManager cm=(ClipboardManager)getSystemService(Context.CLIPBOARD_SERVICE);cm.setPrimaryClip(ClipData.newPlainText("Priora OBD report",report));Toast.makeText(this,"Отчёт скопирован. Можно вставить в чат.",Toast.LENGTH_LONG).show();}
    protected void onDestroy(){super.onDestroy();worker.shutdownNow();try{if(socket!=null)socket.close();}catch(Exception ignored){}}
}