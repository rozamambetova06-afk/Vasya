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
    private List<BluetoothDevice> paired=new ArrayList<>(); private volatile boolean liveMonitoring=false;
    public void onCreate(Bundle b){super.onCreate(b);ui();if(Build.VERSION.SDK_INT>=31&&checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT},10);refresh();}
    private TextView label(String s,int z){TextView t=new TextView(this);t.setText(s);t.setTextSize(z);t.setPadding(0,12,0,12);return t;}
    private void btn(LinearLayout l,String s,View.OnClickListener c){Button b=new Button(this);b.setText(s);b.setOnClickListener(c);l.addView(b);}
    private void ui(){ScrollView sc=new ScrollView(this);LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setPadding(24,24,24,24);sc.addView(l);
      l.addView(label("Priora Diagnostic PRO",26));l.addView(label("Диагностика двигателя LADA Priora через ELM327 Bluetooth. Включите зажигание и подключитесь к сопряжённому адаптеру.",16));
      status=label("Статус: не подключено",16);l.addView(status);devices=new Spinner(this);l.addView(devices);btn(l,"Обновить Bluetooth",v->refresh());btn(l,"Подключиться к ELM327",v->connect());btn(l,"Автоопределение ЭБУ / протокола",v->identifyEcu());
      l.addView(label("ЕДИНАЯ ДИАГНОСТИКА",20));
      btn(l,"ПОЛНАЯ ДИАГНОСТИКА — ОДИН ОБЩИЙ ОТЧЁТ",v->runFullDiagnostic());
      btn(l,"НАЧАТЬ / ОСТАНОВИТЬ МОНИТОРИНГ В ДВИЖЕНИИ",v->toggleLiveMonitoring());
      btn(l,"Скопировать весь отчёт",v->copyReport());l.addView(label("ОТЧЁТ / РАСШИФРОВКА",18));result=label("Подключитесь и запустите диагностику. Здесь появятся коды, описания и PID.",14);l.addView(result);
      l.addView(label("Примечание: это стандартная OBD-II диагностика двигателя. ABS, airbag, кузовные и другие блоки могут требовать фирменный протокол/оборудование; приложение не имитирует их результаты.",13));setContentView(sc);}
    private void refresh(){try{BluetoothAdapter a=BluetoothAdapter.getDefaultAdapter();if(a==null){status.setText("Bluetooth недоступен");return;}if(Build.VERSION.SDK_INT>=31&&checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT},10);return;}paired=new ArrayList<>(a.getBondedDevices());ArrayList<String> names=new ArrayList<>();for(BluetoothDevice d:paired)names.add((d.getName()==null?"ELM327":d.getName())+" / "+d.getAddress());if(names.isEmpty())names.add("Сопрягите ELM327 в настройках Bluetooth");devices.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,names));}catch(Exception e){status.setText("Не удалось прочитать Bluetooth устройства");}}
    private void connect(){if(paired.isEmpty()){status.setText("Сначала сопрягите ELM327 в системных настройках Bluetooth");return;}BluetoothDevice d=paired.get(devices.getSelectedItemPosition());status.setText("Соединение…");worker.execute(()->{try{BluetoothAdapter.getDefaultAdapter().cancelDiscovery();BluetoothSocket s=d.createRfcommSocketToServiceRecord(SPP);s.connect();socket=s;in=s.getInputStream();out=s.getOutputStream();String init=autoDetectProtocol();runOnUiThread(()->{status.setText("Подключено: "+d.getName()+"; "+(init.contains("ЭБУ отвечает")?"протокол подобран автоматически":"автопоиск завершён, ответа ЭБУ нет"));show("Автонастройка ELM327 и протокола:\n"+init);});}catch(Exception e){runOnUiThread(()->status.setText("Не удалось подключиться: проверьте адаптер, сопряжение и зажигание"));}});}
    private String autoDetectProtocol() throws Exception {
        StringBuilder log=new StringBuilder();
        String setup=send("ATZ\nATE0\nATL0\nATS0\nATH0\nATCAF1\nATCFC1\nATAT2\nATSP0");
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
    private boolean hasEcuReply(String s){String h=s.toUpperCase(Locale.US).replaceAll("[^0-9A-F]","");return h.contains("4100")||h.contains("NO DATA")==false && h.matches(".*41[0-9A-F]{2}.*");}
    private void runFullDiagnostic(){
      if(socket==null||!socket.isConnected()){status.setText("Сначала подключитесь к ELM327");return;}
      status.setText("Полная диагностика запущена… Не выключайте зажигание и не отключайте адаптер.");
      worker.execute(()->{try{
        String commands="ATDP\n0100\n0120\n0140\n0160\n0101\n03\n07\n0A\n0104\n0105\n0106\n0107\n0108\n0109\n010B\n010C\n010D\n010E\n010F\n0110\n0111\n0114\n0115\n011C\n012F\n0142\n0146\n015C\n0202\n0205\n020C\n020D\n020F\n020B\n0600\n0601\n0602\n0902\n0904\n0906";
        String raw=send(commands);
        String decoded=decode(raw);
        String full="Priora Diagnostic PRO — ПОЛНЫЙ ОБЩИЙ ОТЧЁТ OBD-II\n"+new Date()+"\nАвтомобиль: LADA Priora 1.6 16V (конфигурация двигателя не подтверждена)\nПримечание: собраны стандартные OBD-II ответы; фирменные блоки и неподдерживаемые PID не доступны через каждый ELM327.\n\nСЫРЫЕ ДАННЫЕ:\n"+raw+"\n"+decoded+"\n\nПроверки 0100/0120/0140/0160 показывают поддерживаемые диапазоны PID. NO DATA/пустой ответ означает отсутствие ответа на конкретный запрос, а не доказанную поломку.";
        report=full;runOnUiThread(()->{status.setText("Полная диагностика завершена. Скопируй общий отчёт.");show(full);});
      }catch(Exception e){runOnUiThread(()->status.setText("Ошибка полной диагностики: проверьте соединение и зажигание."));}});
    }
    private void toggleLiveMonitoring(){
      if(liveMonitoring){liveMonitoring=false;status.setText("Остановка мониторинга…");return;}
      if(socket==null||!socket.isConnected()){status.setText("Сначала подключитесь к ELM327");return;}
      liveMonitoring=true;
      status.setText("Мониторинг запущен. Не управляйте телефоном во время движения.");
      worker.execute(()->{
        StringBuilder log=new StringBuilder();
        int samples=0;
        try{
          log.append("Priora Diagnostic PRO — ЖУРНАЛ МОНИТОРИНГА ВО ВРЕМЯ ПОЕЗДКИ\n").append(new Date()).append("\n");
          while(liveMonitoring && socket!=null && socket.isConnected()){
            String stamp=new Date().toString();
            String raw=send("010C\n010D\n0105\n0111\n0104\n0106\n0107\n0142");
            String decoded=decode(raw);
            log.append("\n--- Снимок ").append(++samples).append(" / ").append(stamp).append(" ---\n")
               .append(raw).append(decoded).append("\n");
            if(log.length()>45000) log.delete(0,log.length()-35000);
            report=log.toString();
            String shortStatus="Мониторинг: "+samples+" циклов. Последний опрос "+stamp+". Скопируй отчёт после остановки.";
            runOnUiThread(()->{if(liveMonitoring)status.setText(shortStatus);});
            if(!liveMonitoring)break;
            Thread.sleep(1200);
          }
        }catch(Exception e){
          log.append("\nМониторинг прерван: ").append(e.getClass().getSimpleName()).append(" — ").append(String.valueOf(e.getMessage()));
          report=log.toString();
        }finally{
          liveMonitoring=false;
          report=log.toString();
          runOnUiThread(()->{status.setText("Мониторинг остановлен. Скопируй журнал и отправь его для анализа.");show(report);});
        }
      });
    }
    private void run(String cmds){if(socket==null||!socket.isConnected()){status.setText("Сначала подключитесь к ELM327");return;}status.setText("Выполняется диагностика…");worker.execute(()->{try{String raw=send(cmds);String decoded=decode(raw);report="Priora Diagnostic PRO — отчёт OBD-II\n"+new Date()+"\n"+raw+"\n"+decoded+"\n";runOnUiThread(()->{status.setText("Диагностика завершена. Отчёт готов");show(report);});}catch(Exception e){runOnUiThread(()->status.setText("Ошибка обмена: проверьте соединение и включённое зажигание"));}});}
    private String send(String commands)throws Exception{
      StringBuilder all=new StringBuilder();
      for(String c:commands.split("\n")){
        c=c.trim();if(c.isEmpty())continue;
        ByteArrayOutputStream buf=new ByteArrayOutputStream();
        long started=System.currentTimeMillis(), lastByte=started;
        boolean gotPrompt=false;
        out.write((c+"\r").getBytes("US-ASCII"));out.flush();
        while(System.currentTimeMillis()-started<4000){
          if(in.available()>0){
            int x=in.read();
            if(x=='>'){gotPrompt=true;break;}
            if(x>=0){buf.write(x);lastByte=System.currentTimeMillis();}
          }else{
            if(buf.size()>0 && System.currentTimeMillis()-lastByte>1500)break;
            Thread.sleep(20);
          }
        }
        String answer=buf.toString("US-ASCII").replace("\r","\n").trim();
        if(answer.isEmpty())answer=gotPrompt?"(пустой ответ)":"(тайм-аут: нет ответа)";
        all.append(c).append(" -> ").append(answer).append("\n");
      }
      return all.toString();
    }
    private String decode(String raw){
      StringBuilder b=new StringBuilder("РАСШИФРОВКА:\n");
      boolean anyStored=false, anyPending=false, anyPermanent=false, gotDtcResponse=false;
      for(String line:raw.split("\n")){
        String[] parts=line.split("->",2); if(parts.length<2) continue;
        String cmd=parts[0].trim(); String hex=parts[1].replaceAll("[^0-9A-Fa-f]","").toUpperCase(Locale.US);
        if(cmd.equals("03")||cmd.equals("07")||cmd.equals("0A")){
          String prefix=cmd.equals("03")?"43":(cmd.equals("07")?"47":"4A"); int p=hex.indexOf(prefix); if(p<0) continue;
          gotDtcResponse=true; String data=hex.substring(p+2);
          for(int i=0;i+4<=data.length();i+=4){
            String code=data.substring(i,i+4); if(code.equals("0000")) continue;
            String full=formatDtc(code); if(cmd.equals("03")) anyStored=true; else if(cmd.equals("07")) anyPending=true; else anyPermanent=true;
            b.append(cmd.equals("03")?"Сохранённая":(cmd.equals("07")?"Ожидающая":"Постоянная")).append(" ошибка ").append(full).append(" — ").append(dtcName(code)).append("\n");
            b.append("Проверить: ").append(dtcAdvice(full)).append("\n");
          }
        }
      }
      if(!anyStored&&!anyPending&&!anyPermanent){
        if(gotDtcResponse)b.append("В ответах Mode 03/07/0A коды не обнаружены. Это не исключает перемежающуюся неисправность или ошибки в других блоках.\n");
        else b.append("Нет распознаваемого ответа ЭБУ на чтение ошибок.\n");
      }
      for(String line:raw.split("\n")){
        String[] parts=line.split("->",2); if(parts.length<2) continue;
        String cmd=parts[0].trim(); String h=parts[1].replaceAll("[^0-9A-Fa-f]","").toUpperCase(Locale.US);
        try{
          if(cmd.length()==4 && cmd.startsWith("01") && h.length()>=6 && h.startsWith("41")){
            String pid=cmd.substring(2); int A=Integer.parseInt(h.substring(4,6),16);
            int B=h.length()>=8?Integer.parseInt(h.substring(6,8),16):0;
            switch(pid){
              case "04": b.append("Расчётная нагрузка: ").append(String.format(Locale.US,"%.1f",A*100.0/255)).append("%\n"); break;
              case "05": b.append("Температура ОЖ: ").append(A-40).append(" °C\n"); break;
              case "06": b.append("Краткосрочная коррекция топлива B1: ").append(String.format(Locale.US,"%+.1f",(A-128)*100.0/128)).append("%\n"); break;
              case "07": b.append("Долгосрочная коррекция топлива B1: ").append(String.format(Locale.US,"%+.1f",(A-128)*100.0/128)).append("%\n"); break;
              case "08": b.append("Краткосрочная коррекция топлива B2: ").append(String.format(Locale.US,"%+.1f",(A-128)*100.0/128)).append("%\n"); break;
              case "09": b.append("Долгосрочная коррекция топлива B2: ").append(String.format(Locale.US,"%+.1f",(A-128)*100.0/128)).append("%\n"); break;
              case "0B": b.append("Давление во впуске MAP: ").append(A).append(" кПа\n"); break;
              case "0C": b.append("Обороты двигателя: ").append((A*256+B)/4).append(" об/мин\n"); break;
              case "0D": b.append("Скорость: ").append(A).append(" км/ч\n"); break;
              case "0E": b.append("Угол опережения зажигания: ").append(String.format(Locale.US,"%.1f",A/2.0-64)).append("°\n"); break;
              case "0F": b.append("Температура воздуха на впуске: ").append(A-40).append(" °C\n"); break;
              case "10": b.append("Расход воздуха MAF: ").append(String.format(Locale.US,"%.2f",(A*256+B)/100.0)).append(" г/с\n"); break;
              case "11": b.append("Положение дросселя: ").append(String.format(Locale.US,"%.1f",A*100.0/255)).append("%\n"); break;
              case "2F": b.append("Уровень топлива: ").append(String.format(Locale.US,"%.1f",A*100.0/255)).append("%\n"); break;
              case "42": b.append("Напряжение ЭБУ: ").append(String.format(Locale.US,"%.2f",(A*256+B)/1000.0)).append(" В\n"); break;
              case "46": b.append("Температура окружающего воздуха: ").append(A-40).append(" °C\n"); break;
              case "5C": b.append("Температура масла: ").append(A-40).append(" °C\n"); break;
            }
          }
          if(cmd.equals("0101")&&h.startsWith("41")&&h.length()>=6){
            int A=Integer.parseInt(h.substring(4,6),16);
            b.append("MIL/Check Engine: ").append((A&0x80)!=0?"включён":"выключен").append("; счётчик DTC: ").append(A&0x7F).append("\n");
          }
          if(cmd.equals("0902")&&h.contains("4902")){String vin=decodeVin(h);if(!vin.isEmpty())b.append("VIN: ").append(vin).append("\n");}
        }catch(Exception ignored){}
        if(h.contains("NO DATA")) b.append(cmd).append(": нет ответа / PID не поддерживается.\n");
      }
      b.append("\nНе каждый ЭБУ поддерживает все PID и режимы. Сырой ответ сохранён; NO DATA не означает неисправность.");
      return b.toString();
    }
    private String decodeVin(String hex){
      try{int p=hex.indexOf("4902");if(p<0)return "";String d=hex.substring(p+4);StringBuilder out=new StringBuilder();
        for(int i=0;i+2<=d.length();i+=2){int v=Integer.parseInt(d.substring(i,i+2),16);if(v>=32&&v<=126)out.append((char)v);}
        String v=out.toString().replaceAll("[^A-HJ-NPR-Z0-9]","");return v.length()>=17?v.substring(0,17):"";
      }catch(Exception e){return "";}
    }
    private String dtcAdvice(String code){
      if(code.equals("P0336"))return "проверить разъём и жгут датчика коленвала, крепление/зазор, задающий диск и сигнал осциллографом; код не доказывает поломку самого датчика.";
      if(code.equals("P0507"))return "проверить подсос воздуха, дроссельный узел, регулятор холостого хода (если установлен) и фактические обороты.";
      if(code.startsWith("P030"))return "проверить свечи, катушки/модуль, провода (если установлены), форсунки и компрессию.";
      if(code.equals("P0171")||code.equals("P0172"))return "сопоставить топливные коррекции, давление топлива, подсос воздуха и данные MAF/MAP.";
      return "сверить стоп-кадр, текущие параметры и проводку соответствующей цепи; код задаёт направление проверки, а не указывает однозначно на деталь.";
    }
    private String formatDtc(String x){int a=Integer.parseInt(x.substring(0,1),16);char[] p={'P','C','B','U'};String prefix=""+p[a>>2];int n=((a&3)<<2)|Integer.parseInt(x.substring(1,2),16);return prefix+n+x.substring(2);}
    private String dtcName(String x){String code=formatDtc(x);Map<String,String> m=new HashMap<>();m.put("P0100","Неисправность цепи измерения расхода воздуха (MAF)");m.put("P0101","Диапазон/характеристика сигнала MAF");m.put("P0115","Неисправность цепи датчика температуры ОЖ");m.put("P0116","Диапазон/характеристика датчика температуры ОЖ");m.put("P0120","Неисправность цепи датчика положения дросселя");m.put("P0130","Неисправность цепи кислородного датчика");m.put("P0171","Слишком бедная смесь");m.put("P0172","Слишком богатая смесь");m.put("P0300","Случайные/множественные пропуски воспламенения");m.put("P0301","Пропуски воспламенения в цилиндре 1");m.put("P0302","Пропуски воспламенения в цилиндре 2");m.put("P0303","Пропуски воспламенения в цилиндре 3");m.put("P0304","Пропуски воспламенения в цилиндре 4");m.put("P0325","Неисправность цепи датчика детонации");m.put("P0336","Датчик коленвала: диапазон/характеристика сигнала вне нормы");m.put("P0340","Неисправность цепи датчика положения распредвала");m.put("P0420","Низкая эффективность каталитического нейтрализатора");m.put("P0443","Неисправность цепи клапана продувки адсорбера");m.put("P0500","Неисправность сигнала скорости автомобиля");m.put("P0507","Обороты холостого хода выше ожидаемых");m.put("P0505","Неисправность системы регулирования холостого хода");m.put("P0601","Ошибка контрольной суммы памяти ЭБУ");m.put("P0700","Запрос системы управления трансмиссией");return m.containsKey(code)?m.get(code):"Стандартный код OBD-II; точное описание зависит от производителя и версии ЭБУ";}
    private void show(String s){result.setText(s);}
    private void copyReport(){if(report.trim().isEmpty())report="Отчёт ещё не сформирован. Подключитесь и нажмите «Проверить все ошибки» или «Live Data».";ClipboardManager cm=(ClipboardManager)getSystemService(Context.CLIPBOARD_SERVICE);cm.setPrimaryClip(ClipData.newPlainText("Priora OBD report",report));Toast.makeText(this,"Отчёт скопирован. Можно вставить в чат.",Toast.LENGTH_LONG).show();}
    protected void onDestroy(){super.onDestroy();worker.shutdownNow();try{if(socket!=null)socket.close();}catch(Exception ignored){}}
}