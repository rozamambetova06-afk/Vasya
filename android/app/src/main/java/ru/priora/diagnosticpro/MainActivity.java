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
    private BluetoothSocket socket; private InputStream in; private OutputStream out; private BluetoothDevice connectedDevice; private String workingProtocol="";
    private Spinner devices; private TextView status,result; private String report=""; private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private List<BluetoothDevice> paired=new ArrayList<>(); private volatile boolean liveMonitoring=false; private volatile boolean drivingRecording=false; private volatile String lastAppError=""; private boolean recoveringConnection=false; private String developerReport=""; private final StringBuilder eventLog=new StringBuilder(); private long eventSeq=0;
    public void onCreate(Bundle b){super.onCreate(b);ui();if(Build.VERSION.SDK_INT>=31&&checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT},10);refresh();}
    private TextView label(String s,int z){TextView t=new TextView(this);t.setText(s);t.setTextSize(z);t.setPadding(0,12,0,12);return t;}
    private void btn(LinearLayout l,String s,View.OnClickListener c){Button b=new Button(this);b.setText(s);b.setOnClickListener(c);l.addView(b);}
    private synchronized void logEvent(String type,String message){eventSeq++;eventLog.append(String.format(Locale.US,"%05d | %s | %s | %s\n",eventSeq,new Date(),type,message==null?"":message));if(eventLog.length()>60000)eventLog.delete(0,eventLog.length()-30000);}
    private String getEventLog(){synchronized(this){return "PRIОRA DIAGNOSTIC PRO 2.0 — ЖИВОЙ ЖУРНАЛ СОБЫТИЙ\nAndroid "+Build.VERSION.RELEASE+" / SDK "+Build.VERSION.SDK_INT+"\nЗаписей: "+eventSeq+"\n-----------------------------\n"+eventLog.toString();}}
    private void ui(){
      logEvent("APP","onCreate / запуск приложения");
      ScrollView sc=new ScrollView(this);
      LinearLayout l=new LinearLayout(this);
      l.setOrientation(1);l.setPadding(24,24,24,24);sc.addView(l);
      l.addView(label("Priora Diagnostic PRO 2.0",26));
      l.addView(label("Диагностика двигателя LADA Priora • ELM327 Bluetooth • OBD-II",16));
      status=label("Статус: не подключено",16);l.addView(status);
      devices=new Spinner(this);l.addView(devices);
      btn(l,"Обновить список Bluetooth",v->refresh());
      btn(l,"Подключиться к ELM327",v->connect());
      l.addView(label("ДИАГНОСТИКА",20));
      btn(l,"ПОЛНАЯ ДИАГНОСТИКА",v->runFullDiagnostic());
      btn(l,"РАСШИРЕННЫЙ АНАЛИЗ ДАТЧИКОВ",v->runAdvancedAnalysis());
      btn(l,"ОПРЕДЕЛИТЬ ЭБУ / ПРОТОКОЛ",v->identifyEcu());
      btn(l,"СТОП-КАДР ОШИБКИ (MODE 02)",v->readFreezeFrame());
      btn(l,"ГОТОВНОСТЬ ЭКОЛОГИЧЕСКИХ МОНИТОРОВ",v->readReadiness());
      btn(l,"ИНФОРМАЦИЯ ОБ ЭБУ / VIN / CAL ID",v->readVehicleInfo());
      btn(l,"Начать / остановить Live Data",v->toggleLiveMonitoring());
      btn(l,"ЗАПИСЬ ПОЕЗДКИ: СТАРТ / СТОП",v->toggleDriveRecording());
      btn(l,"Очистить ошибки ЭБУ",v->confirmClearCodes());
      btn(l,"СКОПИРОВАТЬ ЕДИНЫЙ ОТЧЁТ",v->copyReport());
      l.addView(label("ЕДИНЫЙ ОТЧЁТ",18));
      result=label("Подключитесь к адаптеру и нажмите «Полная диагностика». Результаты всех доступных проверок будут собраны здесь в одном отчёте.",14);
      l.addView(result);
      l.addView(label("Важно: NO DATA и неподдерживаемые параметры не считаются неисправностями. Стандартный OBD-II не гарантирует доступ к ABS, подушкам и другим отдельным блокам.",13));
      setContentView(sc);
    }
    private void refresh(){logEvent("BT","Запрос списка сопряжённых устройств");try{BluetoothAdapter a=BluetoothAdapter.getDefaultAdapter();if(a==null){status.setText("Bluetooth недоступен");return;}if(Build.VERSION.SDK_INT>=31&&checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT},10);return;}paired=new ArrayList<>(a.getBondedDevices());ArrayList<String> names=new ArrayList<>();for(BluetoothDevice d:paired)names.add((d.getName()==null?"ELM327":d.getName())+" / "+d.getAddress());if(names.isEmpty())names.add("Сопрягите ELM327 в настройках Bluetooth");devices.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,names));}catch(Exception e){status.setText("Не удалось прочитать Bluetooth устройства");}}
    private void connect(){logEvent("CONNECT","Пользователь нажал подключение");if(paired.isEmpty()){status.setText("Сначала сопрягите ELM327 в системных настройках Bluetooth");return;}int pos=devices.getSelectedItemPosition();if(pos<0||pos>=paired.size()){status.setText("Выберите реальное сопряжённое OBD-устройство");return;}BluetoothDevice d=paired.get(pos);status.setText("Подключение к "+d.getName()+"…");worker.execute(()->{try{BluetoothAdapter a=BluetoothAdapter.getDefaultAdapter();if(a!=null)a.cancelDiscovery();try{if(socket!=null)socket.close();}catch(Exception ignored){}socket=null;in=null;out=null;BluetoothSocket s=null;Exception first=null;for(int attempt=1;attempt<=3;attempt++){try{try{s=d.createInsecureRfcommSocketToServiceRecord(SPP);s.connect();}catch(Exception insecure){try{if(s!=null)s.close();}catch(Exception ignored){}s=d.createRfcommSocketToServiceRecord(SPP);s.connect();}break;}catch(Exception e){first=e;try{if(s!=null)s.close();}catch(Exception ignored){}s=null;Thread.sleep(700);}}if(s==null)throw new IOException("RFCOMM connect failed after 3 tries",first);socket=s;connectedDevice=d;in=s.getInputStream();out=s.getOutputStream();logEvent("BT_CONNECTED","RFCOMM socket открыт: "+d.getName()+" / "+d.getAddress());Thread.sleep(1200);drainInput();String reset=send("ATZ");Thread.sleep(900);drainInput();String identity=send("ATI");if(!adapterIdentityValid(identity))throw new IOException("ELM не вернул идентификатор на ATI после ATZ. Ответ: "+identity);StringBuilder init=new StringBuilder("Bluetooth SPP: подключено к ").append(d.getName()).append(" / ").append(d.getAddress()).append("\nATZ -> ").append(reset).append("\nATI -> ").append(identity).append("\n");String[] setup={"ATE0","ATL0","ATS0","ATH0","ATAT1","ATST64","ATSP0"};for(String cmd:setup)init.append(send(cmd));String dp=send("ATDP");init.append("ATDP -> ").append(dp);String ecu=send("0100");init.append("Проверка поддерживаемых PID 0100 -> ").append(ecu);if(hasEcuReply(ecu)){workingProtocol="0";init.append("\nЭБУ отвечает на AUTO (протокол 0).");}else{String p5=send("ATSP5");String fastInit=send("ATFI");String rpm=send("010C");init.append("ATSP5 -> ").append(p5).append("\\nATFI (явная KWP Fast Init) -> ").append(fastInit).append("\\nПроверка RPM 010C / KWP FAST после Fast Init -> ").append(rpm);if(positivePid(rpm,"0C")){workingProtocol="5";init.append("\nЭБУ подтвердил KWP FAST, протокол 5.");}else{workingProtocol="";init.append("\nELM отвечает, но ответ ЭБУ пока не подтверждён. Не считать это ошибкой автомобиля.");}}String finalText=init.toString();runOnUiThread(()->{status.setText(workingProtocol.isEmpty()?"Адаптер подключён; связь с ЭБУ не подтверждена":"Адаптер и ЭБУ отвечают");show(finalText);});}catch(Exception e){lastAppError="connect: "+e.getClass().getSimpleName()+": "+e.getMessage();logEvent("EXCEPTION",lastAppError);try{if(socket!=null)socket.close();}catch(Exception ignored){}socket=null;in=null;out=null;String err=lastAppError;runOnUiThread(()->status.setText("Ошибка подключения: "+err));}});}
    private String autoDetectProtocol() throws Exception {
        StringBuilder log=new StringBuilder();
        log.append(send("ATE0")).append("\n");
        log.append(send("ATL0")).append("\n");
        log.append(send("ATS0")).append("\n");
        log.append(send("ATH0")).append("\n");
        log.append(send("ATAT2")).append("\n");

        // This vehicle/ECU has previously been confirmed by the owner as
        // ISO 14230-4 KWP FAST, 10.4 kbaud (ELM protocol 5).
        // Try the known protocol first, and confirm end-to-end with a valid RPM frame.
        log.append(send("ATSP5")).append("\n");
        String rpm=send("010C");
        log.append("Проверка ЭБУ 010C / KWP FAST (10.4 kbaud): ").append(rpm).append("\n");
        if(positivePid(rpm,"0C")){
            workingProtocol="5";
            return log.append("ЭБУ подтвердил KWP FAST полным ответом 41 0C XX XX; протокол 5 сохранён.").toString();
        }

        log.append(send("ATSP0")).append("\n");
        rpm=send("010C");
        log.append("Проверка ЭБУ 010C / AUTO: ").append(rpm).append("\n");
        if(positivePid(rpm,"0C")){
            workingProtocol="0";
            return log.append("Связь подтверждена полным ответом 41 0C XX XX; оставлен AUTO.").toString();
        }
        log.append(send("ATSP4")).append("\n");
        rpm=send("010C");
        log.append("Проверка ЭБУ 010C / KWP SLOW: ").append(rpm).append("\n");
        if(positivePid(rpm,"0C")){
            workingProtocol="4";
            return log.append("Связь подтверждена полным ответом 41 0C XX XX; выбран KWP SLOW.").toString();
        }
        send("ATSP5");
        workingProtocol="5";
        return log.append("Полный ответ ЭБУ на 010C не получен. Вернулся к известному профилю KWP FAST (5); отсутствие ответа не объявляется неисправностью автомобиля.").toString();
    }
    private void identifyEcu(){
        if(socket==null||!socket.isConnected()){status.setText("Сначала подключитесь к ELM327");return;}
        status.setText("Определение ЭБУ…");
        worker.execute(()->{try{
            StringBuilder data=new StringBuilder();
            String[] cmds={"ATE0","ATL0","ATS0","ATH0","ATAT2","ATDP","ATSP5","ATFI","0100","010C","0105","0101","03","ATSP0","010C","0902","0904","0906"};
            for(String c:cmds)data.append(send(c)).append("\n");
            String raw=data.toString();
            String cal=extractCalibration(raw);
            String protocol=extractCommand(raw,"ATDP");
            String verdict="Модель ЭБУ не подтверждена стандартными OBD-запросами.";
            if(!cal.isEmpty()) verdict="Получен идентификатор калибровки: "+cal+". По одному Calibration ID нельзя надёжно подтвердить модель контроллера; требуется сверка с маркировкой ЭБУ или фирменной базой.";
            if(protocol.isEmpty()||protocol.contains("NO DATA")) protocol="протокол не удалось прочитать отдельной командой ATDP";
            String reportText="Priora Diagnostic PRO — определение ЭБУ\n"+new Date()+"\n"+verdict+"\nПротокол: "+protocol+"\n\nСырые ответы (включая повторные запросы при Response Pending):\n"+raw+"\nВывод: положительные ответы 41/43/49 подтверждают обмен с ЭБУ; NO DATA и отрицательные ответы не считаются неисправностью автомобиля.";
            report=reportText;runOnUiThread(()->{status.setText("Определение завершено");show(reportText);});
        }catch(Exception e){runOnUiThread(()->status.setText("Ошибка обмена при определении ЭБУ: проверьте соединение и зажигание"));}});
    }
    private String extractCommand(String raw,String command){
        for(String line:raw.split("\\n")){String[] p=line.split("->",2);if(p.length==2&&p[0].trim().equals(command))return p[1].trim();}
        return "";
    }
    private String extractCalibration(String raw){
        StringBuilder out=new StringBuilder();
        for(String line:raw.split("\\n")){
            String[] p=line.split("->",2);if(p.length!=2||!p[0].trim().equals("0904"))continue;
            String h=p[1].replaceAll("[^0-9A-Fa-f]","").toUpperCase(Locale.US);
            for(int i=0;i+2<=h.length();i+=2){int v=Integer.parseInt(h.substring(i,i+2),16);if(v>=32&&v<=126)out.append((char)v);}
        }
        return out.toString().replaceAll("[^A-Za-z0-9._-]","");
    }
    private boolean hasEcuReply(String s){
        if(s==null)return false;
        String u=s.toUpperCase(Locale.US);
        return positivePid(u,"00")||positivePid(u,"0C")||positivePid(u,"05")||
               positivePid(u,"11")||positivePid(u,"01")||u.matches("(?s).*43[0-9A-F]{4,}.*");
    }
    private void runAdvancedAnalysis(){
      if(socket==null||!socket.isConnected()){status.setText("Сначала подключитесь к ELM327");return;}
      status.setText("Проверка связи с ELM327 и ЭБУ…");
      worker.execute(()->{try{
        String connectionProblem=verifyEcuConnection();
        if(!connectionProblem.isEmpty()){String failed="Priora Diagnostic PRO — ПРОВЕРКА ПОДКЛЮЧЕНИЯ\n"+new Date()+"\n"+connectionProblem+"\nОпрос датчиков остановлен, чтобы не создавать ложный отчёт из UNABLE TO CONNECT. Включённого зажигания обычно достаточно; двигатель запускать для обычной диагностики не требуется.";report=failed;runOnUiThread(()->{status.setText("Нет связи с ЭБУ. Проверьте адаптер и подключение.");show(failed);});return;}
        StringBuilder raw=new StringBuilder();
        StringBuilder decoded=new StringBuilder();
        raw.append("Priora Diagnostic PRO — РАСШИРЕННЫЙ АНАЛИЗ ДАТЧИКОВ\n")
           .append(new Date()).append("\n")
           .append("Сбор пяти последовательных снимков стандартных параметров двигателя. Автомобиль должен стоять на месте; тест не требует действий с телефоном во время движения.\n")
           .append("Параметры: обороты, температура ОЖ и впуска, нагрузка, коррекции топлива, MAP, MAF, дроссель, кислородные датчики, напряжение ЭБУ. Дополнительно — готовность OBD и Mode 06.\n\n");
        int positive=0;
        for(int i=1;i<=5;i++){
          String sample=send("010C\n0105\n0104\n0106\n0107\n010B\n010F\n0110\n0111\n0114\n0115\n0142");
          raw.append("--- ЗАМЕР ").append(i).append(" / ").append(new Date()).append(" ---\n").append(sample).append("\n");
          decoded.append("--- РАСШИФРОВКА ЗАМЕРА ").append(i).append(" ---\n").append(decode(sample)).append("\n\n");
          if(sample.matches("(?s).*41(0C|05|04|06|07|0B|0F|10|11|14|15|42).*"))positive++;
          if(i<5)Thread.sleep(1500);
        }
        String extra=send("0101\n011C\n0600\n0601\n0602");
        raw.append("--- СТАТУС МОНИТОРОВ И MODE 06 ---\n").append(extra).append("\n");
        String full=raw.toString()+"\n"+decoded.toString()
          +"АВТОМАТИЧЕСКАЯ ОЦЕНКА: получено положительных снимков: "+positive+" из 5.\n"
          +"Сравнивайте повторяемость показаний между замерами. Резкие скачки при неизменных условиях могут указывать на нестабильный сигнал, но сами по себе не доказывают неисправность датчика.\n"
          +"Топливные коррекции оцениваются корректнее на полностью прогретом двигателе в замкнутом контуре; показания кислородных датчиков зависят от типа датчика и режима ЭБУ.\n"
          +"MAP и MAF оцениваются совместно с оборотами и нагрузкой. Универсальные пороги для всех прошивок Priora применять нельзя.\n"
          +"Ограничение: стандартный OBD-II не гарантирует доступ к счётчикам пропусков, заданным значениям, адаптациям и фирменным параметрам ЭБУ. Для них может понадобиться совместимый K-line/USB или специализированный диагностический интерфейс.\n";
        report=full;
        runOnUiThread(()->{status.setText("Расширенный анализ завершён. Скопируй общий отчёт.");show(full);});
      }catch(Exception e){runOnUiThread(()->status.setText("Ошибка расширенного анализа: проверьте соединение и зажигание."));}});
    }
    private void runFullDiagnostic(){
      if(socket==null||!socket.isConnected()){status.setText("Сначала подключитесь к ELM327");return;}
      status.setText("Проверка связи с ELM327 и ЭБУ перед диагностикой…");
      worker.execute(()->{try{
        String identity=send("ATI");
        String protocolInfo=send("ATDP");
        // ATDP is the adapter's selected protocol, not proof of ECU communication.
        String handshake=send("0100\n010C\n0105\n0101\n03");
        if(!hasAnyEcuFrame(handshake)){
          String failed="Priora Diagnostic PRO — ПОЛНЫЙ ОБЩИЙ ОТЧЁТ OBD-II\\n"+new Date()+
            "\\nELM327 ATI: "+identity+"\\nВыбранный протокол ATDP: "+protocolInfo+
            "\\nСтатус ЭБУ: СВЯЗЬ НЕ ПОДТВЕРЖДЕНА\\n\\nКОНТРОЛЬНЫЕ ЗАПРОСЫ:\\n"+handshake+
            "\\n\\nМассовый опрос PID остановлен, чтобы не выдавать десятки UNABLE TO CONNECT за результаты диагностики.\\n"+
            "ATDP показывает выбранный протокол адаптера, а не факт ответа ЭБУ. Проверьте зажигание, посадку адаптера, питание/массу ЭБУ и диагностическую линию K-line; сверить правильность протокола/инициализации. Не менять детали по этому отчёту.";
          report=failed;runOnUiThread(()->{status.setText("ЭБУ не ответил на контрольные запросы. Полный опрос остановлен.");show(failed);});return;
        }
        String commands="ATDP\\n0100\\n0120\\n0140\\n0160\\n0101\\n03\\n07\\n0A\\n0103\\n0104\\n0105\\n0106\\n0107\\n0108\\n0109\\n010B\\n010C\\n010D\\n010E\\n010F\\n0110\\n0111\\n0114\\n0115\\n011C\\n012F\\n0142\\n0146\\n015C\\n0202\\n0205\\n020C\\n020D\\n020F\\n020B\\n0600\\n0601\\n0602\\n0902\\n0904\\n0906";
        String raw=handshake+"\\n"+send(commands);
        String decoded=decode(raw);
        String full="Priora Diagnostic PRO — ПОЛНЫЙ ОБЩИЙ ОТЧЁТ OBD-II\n"+new Date()+"\nELM327 ATI: "+identity+"\nПротокол ATDP: "+protocolInfo+"\nАвтомобиль: LADA Priora 1.6 8V (по данным владельца; ЭБУ и прошивка требуют идентификации)\nПримечание: собраны стандартные OBD-II ответы; фирменные блоки и неподдерживаемые PID не доступны через каждый ELM327.\n\nСЫРЫЕ ДАННЫЕ:\n"+raw+"\n"+decoded+"\n\n"+DiagnosisEngine.analyze(raw)+"\nПроверки 0100/0120/0140/0160 показывают поддерживаемые диапазоны PID. NO DATA/пустой ответ означает отсутствие ответа на конкретный запрос, а не доказанную поломку.";
        report=full;runOnUiThread(()->{status.setText("Полная диагностика завершена. Скопируй общий отчёт.");show(full);});
      }catch(Exception e){runOnUiThread(()->status.setText("Ошибка полной диагностики: проверьте соединение и зажигание."));}});
    }
    private boolean elmResponds(String raw){
      if(raw==null)return false;
      String u=raw.toUpperCase(Locale.US);
      return u.contains("-> OK") || u.contains("-> ELM") || u.contains("-> AUTO,") || u.contains("-> ISO ");
    }
    private boolean positivePid(String raw,String pid){
      if(raw==null)return false;
      String h=raw.toUpperCase(Locale.US).replaceAll("[^0-9A-F]","");
      String marker="41"+pid.toUpperCase(Locale.US);
      int at=h.indexOf(marker);
      return at>=0 && h.length()>=at+(pid.equalsIgnoreCase("0C")?8:6);
    }
    private void toggleLiveMonitoring(){
      if(drivingRecording){status.setText("Сначала остановите запись поездки.");return;}
      if(liveMonitoring){liveMonitoring=false;status.setText("Остановка мониторинга…");return;}
      if(socket==null||!socket.isConnected()){status.setText("Bluetooth не подключён. Сначала подключитесь к ELM327.");return;}
      liveMonitoring=true;
      status.setText("Мониторинг запущен. Во время движения телефон не трогать; настройку выполняйте только на стоянке.");
      worker.execute(()->{
        StringBuilder log=new StringBuilder();
        int samples=0, failedEcu=0;
        try{
          log.append("Priora Diagnostic PRO — ЖУРНАЛ МОНИТОРИНГА\n").append(new Date()).append("\n")
             .append("Состояния Bluetooth / ELM327 / ЭБУ проверяются раздельно. NO DATA не является кодом неисправности.\n");
          while(liveMonitoring){
            if(socket==null||!socket.isConnected()){
              log.append("\n").append(new Date()).append(" — Bluetooth: СОЕДИНЕНИЕ РАЗОРВАНО; опрос остановлен. Переподключите адаптер.\n");
              report=log.toString(); break;
            }
            String stamp=new Date().toString();
            StringBuilder cycle=new StringBuilder();
            // Do not use bare AT as a liveness test: many ELM327 clones return "?" to it.
            // First ask the ECU for RPM; this is the meaningful end-to-end check.
            String identity=send("ATI");
            cycle.append("Проверка адаптера (ATI): ").append(identity).append("\n");
            boolean elmOk=adapterIdentityValid(identity);
            String allPids=send("0100\n0101\n03\n010C\n010D\n0105\n0111\n0104\n0106\n0107\n0142");
            cycle.append(allPids).append(decode(allPids));
            boolean ecuOk=hasAnyEcuFrame(allPids);
            if(ecuOk)failedEcu=0;else failedEcu++;
            if(elmOk&&ecuOk){
              cycle.append("СОСТОЯНИЕ: ELM327 и ЭБУ отвечают хотя бы на часть запросов. NO DATA по отдельным PID не останавливает цикл.\n");
            }else if(elmOk){
              cycle.append("СОСТОЯНИЕ: ELM327 отвечает, но ни один проверочный запрос не дал распознаваемого ответа ЭБУ. Все сырые ответы сохранены; диагностика не прерывается из-за отсутствия RPM.\n");
              if(failedEcu>=3)cycle.append("Подсказка: несколько циклов без ответа ЭБУ. Проверьте питание/массу ЭБУ, диагностическую линию, контакт колодки и настройки протокола.\n");
            }else{
              cycle.append("СОСТОЯНИЕ: идентификатор ELM327 не подтверждён. Сырые ответы сохранены; проверьте адаптер и Bluetooth.\n");
            }
            log.append("\n--- Цикл ").append(++samples).append(" / ").append(stamp).append(" ---\n").append(cycle);
            if(log.length()>45000)log.delete(0,log.length()-35000);
            report=log.toString();
            final int count=samples;
            final String state=hasAnyEcuFrame(allPids)?"ЭБУ отвечает на часть запросов":"нет распознанного ответа ЭБУ";
            runOnUiThread(()->{if(liveMonitoring)status.setText("Мониторинг: "+count+" циклов. "+state+".");});
            if(!liveMonitoring)break;
            Thread.sleep(2500);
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

    private void toggleDriveRecording(){
      if(drivingRecording){drivingRecording=false;status.setText("Остановка записи поездки…");return;}
      if(socket==null||!socket.isConnected()){status.setText("Bluetooth не подключён. Сначала подключитесь к ELM327.");return;}
      if(liveMonitoring)liveMonitoring=false;
      drivingRecording=true;
      getWindow().addFlags(128);
      status.setText("Запись поездки запущена. Телефон во время движения не трогать.");
      worker.execute(()->{
        StringBuilder log=new StringBuilder();
        int samples=0, idleHighCount=0, idleRiseEvents=0, connectionFailures=0, ectRoadDropEvents=0;
        double highestEct=Double.NaN, lowestRoadEct=Double.NaN, lastRoadEct=Double.NaN; boolean warmSeen=false;
        double previousIdleRpm=-1;
        List<Double> rpmHistory=new ArrayList<>(), ectHistory=new ArrayList<>(), tpsHistory=new ArrayList<>(), stftHistory=new ArrayList<>(), ltftHistory=new ArrayList<>(), mafHistory=new ArrayList<>(), voltageHistory=new ArrayList<>();
        long started=System.currentTimeMillis();
        try{
          log.append("PRIОRA DIAGNOSTIC PRO — ЗАПИСЬ ПОЕЗДКИ / ДИНАМИЧЕСКИЙ ЖУРНАЛ\n")
             .append("Начало: ").append(new Date(started)).append("\n")
             .append("Автомобиль: LADA Priora 1.6 8V; ЭБУ KWP FAST (профиль владельца, идентификация не завершена).\n")
             .append("Параметры каждого цикла: RPM, скорость, ОЖ, дроссель, MAF, STFT/LTFT, нагрузка, напряжение (если поддерживается).\n")
             .append("Запись идёт автоматически. Не управляйте телефоном во время движения.\n")
             .append("NO DATA/неподдерживаемый PID не считается неисправностью.\n\n");
          while(drivingRecording){
            if(socket==null||!socket.isConnected()){
              log.append("\nСОБЫТИЕ: Bluetooth-соединение потеряно; запись прекращена.\n");
              break;
            }
            String stamp=new Date().toString();
            String raw=send("010C\n010D\n0105\n0111\n0110\n0106\n0107\n0104\n0142");
            Double rpm=parsePidValue(raw,"0C");
            Double speed=parsePidValue(raw,"0D");
            Double ect=parsePidValue(raw,"05");
            Double tps=parsePidValue(raw,"11");
            Double maf=parsePidValue(raw,"10");
            Double stft=parsePidValue(raw,"06");
            Double ltft=parsePidValue(raw,"07");
            Double load=parsePidValue(raw,"04");
            Double volts=parsePidValue(raw,"42");
            samples++;
            addValid(rpmHistory,rpm); addValid(ectHistory,ect); addValid(tpsHistory,tps); addValid(stftHistory,stft); addValid(ltftHistory,ltft); addValid(mafHistory,maf); addValid(voltageHistory,volts);
            log.append("--- ЗАМЕР ").append(samples).append(" | ").append(stamp).append(" ---\n")
               .append("RPM=").append(valueOrNA(rpm)).append("; SPEED=").append(valueOrNA(speed))
               .append("; ECT=").append(valueOrNA(ect)).append("; TPS=").append(valueOrNA(tps))
               .append("; MAF=").append(valueOrNA(maf)).append("; STFT=").append(valueOrNA(stft))
               .append("; LTFT=").append(valueOrNA(ltft)).append("; LOAD=").append(valueOrNA(load))
               .append("; VOLT=").append(valueOrNA(volts)).append("\n")
               .append(raw).append("\n");
            if(ect!=null){ if(Double.isNaN(highestEct)||ect>highestEct)highestEct=ect; if(ect>=80.0)warmSeen=true; }
            if(speed!=null && speed>=50.0 && ect!=null){
              if(Double.isNaN(lowestRoadEct)||ect<lowestRoadEct)lowestRoadEct=ect;
              if(!Double.isNaN(lastRoadEct)&&lastRoadEct-ect>=8.0){
                ectRoadDropEvents++;
                log.append("ТЕМПЕРАТУРНОЕ СОБЫТИЕ: ОЖ упала на ").append(String.format(Locale.US,"%.0f",lastRoadEct-ect)).append("°C между замерами при скорости >=50 км/ч (предыдущее ").append(String.format(Locale.US,"%.0f",lastRoadEct)).append("°C, текущее ").append(String.format(Locale.US,"%.0f",ect)).append("°C). Проверить датчик и термостат; событие не доказывает неисправность детали.\\n");
              }
              lastRoadEct=ect;
            }
            if(warmSeen && speed!=null && speed>=50.0 && ect!=null && ect<=60.0){
              log.append("ГИПОТЕЗА ОХЛАЖДЕНИЯ В ДОРОГЕ: двигатель ранее достиг >=80°C, сейчас при скорости >=50 км/ч ОЖ <=60°C. Возможен термостат, не закрывающийся/открывающийся слишком рано, либо ошибка измерения температуры. Проверить прогрев и патрубки, сверить OBD с независимым термометром; гипотеза не подтверждена.\\n");
            }
            if(rpm!=null && speed!=null && speed<=1.0){
              if(rpm>=1200.0){
                idleHighCount++;
                if(idleHighCount==2){
                  idleRiseEvents++;
                  log.append("СОБЫТИЕ: повышенные обороты на неподвижном автомобиле (два последовательных замера >=1200 об/мин): ")
                     .append(String.format(Locale.US,"%.0f",rpm)).append(" об/мин. Это наблюдение, не диагноз.\n");
                }
              }else idleHighCount=0;
              if(previousIdleRpm>=0 && rpm-previousIdleRpm>=300.0){
                idleRiseEvents++;
                log.append("СОБЫТИЕ: скачок оборотов на холостом ходу +")
                   .append(String.format(Locale.US,"%.0f",rpm-previousIdleRpm))
                   .append(" об/мин между соседними замерами. Сверить дроссель, MAF и коррекции.\n");
              }
              previousIdleRpm=rpm;
            }else{
              idleHighCount=0;
              previousIdleRpm=-1;
            }
            if(rpm!=null && speed!=null && speed<=1.0 && rpm<1200.0 && ect!=null && ect>=60.0){
              log.append("КОРРЕЛЯЦИЯ P0507: текущие обороты ").append(String.format(Locale.US,"%.0f",rpm)).append(" об/мин при неподвижном авто и ОЖ ").append(String.format(Locale.US,"%.0f",ect)).append("°C; само текущее значение не подтверждает повышенный ХХ. Сравнить со стоп-кадром и замерами в момент появления кода.\\n");
            }
            if(rpm!=null && rpm>=1200.0 && speed!=null && speed<=1.0){
              log.append("КОРРЕЛЯЦИЯ: RPM повышены на стоящем автомобиле; в этом же замере TPS=").append(valueOrNA(tps)).append("%, STFT=").append(valueOrNA(stft)).append("%, LTFT=").append(valueOrNA(ltft)).append("%, MAF=").append(valueOrNA(maf)).append(" г/с. Эти параметры нужно сопоставить между несколькими циклами; один набор не определяет причину.\\n");
            }
            if(rpm==null)connectionFailures++;
            if(log.length()>140000){
              log.delete(0,log.length()-100000);
              log.insert(0,"[Ранние строки удалены: ограничение размера журнала. Полный цикл записи продолжался.]\n");
            }
            final int count=samples;
            final String state=(rpm==null?"нет ответа RPM":String.format(Locale.US,"RPM %.0f",rpm));
            runOnUiThread(()->{if(drivingRecording)status.setText("Запись поездки: "+count+" замеров; "+state+". Телефон не трогать.");});
            if(!drivingRecording)break;
            Thread.sleep(1200);
          }
        }catch(Exception e){
          log.append("\nЗАПИСЬ ПРЕРВАНА: ").append(e.getClass().getSimpleName()).append(" — ").append(String.valueOf(e.getMessage())).append("\n");
          logEvent("DRIVE_RECORD_ERROR",e.getClass().getSimpleName()+": "+e.getMessage());
        }finally{
          drivingRecording=false;
          runOnUiThread(()->getWindow().clearFlags(128));
          log.append("\nИТОГ ЗАПИСИ\nОкончание: ").append(new Date())
             .append("\nДлительность: ").append((System.currentTimeMillis()-started)/1000).append(" сек.")
             .append("\nКоличество замеров: ").append(samples)
             .append("\nСобытий повышения/скачка оборотов на холостом ходу: ").append(idleRiseEvents)
             .append("\nЦиклов без распознанного RPM: ").append(connectionFailures)
             .append("\nВажно: порог 1200 об/мин используется только для отметки наблюдения на стоящем автомобиле. Он не является заводским нормативом для всех прошивок Priora. Отчёт не заменяет фирменную диагностику.\n");
          report=log.toString();
          logEvent("DRIVE_RECORD_STOP","Замеров: "+samples+"; событий: "+idleRiseEvents);
          runOnUiThread(()->{status.setText("Запись поездки остановлена. Скопируй отчёт и отправь его для анализа.");show(report);});
        }
      });
    }
    private void addValid(List<Double> values,Double value){if(value!=null&&!Double.isNaN(value)&&!Double.isInfinite(value))values.add(value);}
    private String seriesSummary(List<Double> values,String unit){
      if(values==null||values.isEmpty())return "нет данных";
      double min=Double.POSITIVE_INFINITY,max=Double.NEGATIVE_INFINITY,sum=0;
      for(double v:values){min=Math.min(min,v);max=Math.max(max,v);sum+=v;}
      double first=values.get(0),last=values.get(values.size()-1);
      return String.format(Locale.US,"n=%d; min=%.1f; max=%.1f; среднее=%.1f %s; начало=%.1f; конец=%.1f; изменение=%.1f",values.size(),min,max,sum/values.size(),unit,first,last,last-first);
    }
    private Double parsePidValue(String raw,String pid){
      if(raw==null)return null;
      String marker="41"+pid.toUpperCase(Locale.US);
      for(String line:raw.split("\\r?\\n")){
        String[] parts=line.split("->",2);
        if(parts.length!=2)continue;
        String cmd=parts[0].trim().toUpperCase(Locale.US);
        if(!cmd.equals("01"+pid.toUpperCase(Locale.US)))continue;
        String h=parts[1].replaceAll("[^0-9A-Fa-f]","").toUpperCase(Locale.US);
        int at=h.indexOf(marker);
        if(at<0)continue;
        String d=h.substring(at+marker.length());
        try{
          if(pid.equals("0C")||pid.equals("10")||pid.equals("42")){
            if(d.length()<4)return null;
            int v=Integer.parseInt(d.substring(0,4),16);
            if(pid.equals("0C"))return v/4.0;
            if(pid.equals("10"))return v/100.0;
            return v/1000.0;
          }
          if(d.length()<2)return null;
          int a=Integer.parseInt(d.substring(0,2),16);
          switch(pid){
            case "04": case "11": return a*100.0/255.0;
            case "05": case "0F": return (double)(a-40);
            case "06": case "07": return (a-128)*100.0/128.0;
            case "0D": return (double)a;
            default: return (double)a;
          }
        }catch(Exception ignored){return null;}
      }
      return null;
    }
    private String valueOrNA(Double v){
      return v==null?"нет данных":String.format(Locale.US,"%.1f",v);
    }

    private void readFreezeFrame(){
      if(socket==null||!socket.isConnected()){status.setText("Сначала подключитесь к ELM327");return;}
      status.setText("Чтение стоп-кадра…");
      worker.execute(()->{try{
        String problem=verifyEcuConnection();
        if(!problem.isEmpty()){report="Стоп-кадр не прочитан: "+problem;runOnUiThread(()->{status.setText("Нет связи с ЭБУ");show(report);});return;}
        String raw=send("0200\n0202\n0204\n0205\n0206\n0207\n020B\n020C\n020D\n020F\n0210\n0211");
        String text="Priora Diagnostic PRO — СТОП-КАДР (MODE 02)\\n"+new Date()+"\\n"+
          "Стоп-кадр — сохранённый набор параметров в момент регистрации определённой эмиссионной ошибки. Он доступен только если ЭБУ поддерживает Mode 02 и сохранил кадр.\\n"+
          "СЫРЫЕ ОТВЕТЫ:\\n"+raw+"\\n"+decode(raw)+"\\n"+
          "Если получено NO DATA, это означает отсутствие доступного ответа, а не неисправность датчика.";
        report=text;runOnUiThread(()->{status.setText("Чтение стоп-кадра завершено");show(text);});
      }catch(Exception e){runOnUiThread(()->status.setText("Ошибка чтения стоп-кадра: "+e.getMessage()));}});
    }
    private void readReadiness(){
      if(socket==null||!socket.isConnected()){status.setText("Сначала подключитесь к ELM327");return;}
      status.setText("Проверка готовности OBD-мониторов…");
      worker.execute(()->{try{
        String problem=verifyEcuConnection();
        if(!problem.isEmpty()){report="Мониторы не прочитаны: "+problem;runOnUiThread(()->{status.setText("Нет связи с ЭБУ");show(report);});return;}
        String raw=send("0101\n0100\n0120\n0140\n0160\n011C\n0600\n0601\n0602");
        String text="Priora Diagnostic PRO — ГОТОВНОСТЬ МОНИТОРОВ OBD-II\\n"+new Date()+"\\n"+
          "Запросы включают статус MIL/DTC, карты поддерживаемых PID, тип стандарта OBD и Mode 06 (результаты встроенных тестов, если доступны).\\n"+
          "СЫРЫЕ ОТВЕТЫ:\\n"+raw+"\\n"+decode(raw)+"\\n"+
          "Статус NOT READY после сброса ошибок или отключения аккумулятора может быть нормальным до завершения ездового цикла. Не проходите тесты во время движения с телефоном в руках.";
        report=text;runOnUiThread(()->{status.setText("Проверка мониторов завершена");show(text);});
      }catch(Exception e){runOnUiThread(()->status.setText("Ошибка проверки мониторов: "+e.getMessage()));}});
    }
    private void readVehicleInfo(){
      if(socket==null||!socket.isConnected()){status.setText("Сначала подключитесь к ELM327");return;}
      status.setText("Чтение идентификаторов автомобиля…");
      worker.execute(()->{try{
        String problem=verifyEcuConnection();
        if(!problem.isEmpty()){report="Идентификаторы не прочитаны: "+problem;runOnUiThread(()->{status.setText("Нет связи с ЭБУ");show(report);});return;}
        String raw=send("0900\n0902\n0904\n0906\nATDP");
        String text="Priora Diagnostic PRO — ИДЕНТИФИКАЦИЯ\\n"+new Date()+"\\n"+
          "VIN: "+(decodeVin(raw).isEmpty()?"ЭБУ не предоставил VIN":decodeVin(raw))+"\\n"+
          "Калибровочный ID и CVN могут отсутствовать в конкретной прошивке. Они не заменяют маркировку контроллера.\\n"+
          "Протокол: "+extractCommand(raw,"ATDP")+"\\nСЫРЫЕ ОТВЕТЫ:\\n"+raw;
        report=text;runOnUiThread(()->{status.setText("Чтение идентификаторов завершено");show(text);});
      }catch(Exception e){runOnUiThread(()->status.setText("Ошибка идентификации: "+e.getMessage()));}});
    }
    private void confirmClearCodes(){
      if(socket==null||!socket.isConnected()){status.setText("Сначала подключитесь к ELM327");return;}
      new AlertDialog.Builder(this).setTitle("Очистить ошибки ЭБУ?")
        .setMessage("Команда Mode 04 удаляет сохранённые эмиссионные DTC и стоп-кадр, а также может сбросить готовность мониторов. Сначала сохраните отчёт. Очистка не устраняет причину неисправности. Продолжить?")
        .setNegativeButton("Отмена",(d,w)->d.dismiss())
        .setPositiveButton("Очистить",(d,w)->{status.setText("Отправка команды очистки…");worker.execute(()->{try{
          String problem=verifyEcuConnection();
          if(!problem.isEmpty()){report="Очистка отменена: "+problem;runOnUiThread(()->{status.setText("Нет связи с ЭБУ; ничего не очищено");show(report);});return;}
          String raw=send("04");
          String text="Priora Diagnostic PRO — КОМАНДА ОЧИСТКИ DTC (MODE 04)\\n"+new Date()+"\\n"+raw+"\\n"+
            (raw.toUpperCase(Locale.US).contains("44")?"ЭБУ вернул положительный ответ на команду очистки. Повторно прочитайте ошибки и проверьте готовность мониторов.":"Положительный ответ ЭБУ не подтверждён. Не считайте ошибки очищенными.")+"\\n"+
            "Очистка не ремонтирует неисправность; активные ошибки могут появиться снова.";
          report=text;runOnUiThread(()->{status.setText("Команда очистки обработана");show(text);});
        }catch(Exception e){runOnUiThread(()->status.setText("Ошибка команды очистки: "+e.getMessage()));}});})
        .show();
    }
    private void run(String cmds){if(socket==null||!socket.isConnected()){status.setText("Сначала подключитесь к ELM327");return;}status.setText("Выполняется диагностика…");worker.execute(()->{try{String raw=send(cmds);String decoded=decode(raw);report="Priora Diagnostic PRO — отчёт OBD-II\n"+new Date()+"\n"+raw+"\n"+decoded+"\n";runOnUiThread(()->{status.setText("Диагностика завершена. Отчёт готов");show(report);});}catch(Exception e){runOnUiThread(()->status.setText("Ошибка обмена: проверьте соединение и включённое зажигание"));}});}
    private boolean adapterIdentityValid(String raw){
      if(raw==null)return false;
      String u=raw.toUpperCase(Locale.US);
      return u.contains("ELM327")||u.contains("ELM329");
    }
    private boolean adapterResponds(String raw){if(raw==null)return false;String u=raw.toUpperCase(Locale.US);return u.contains("-> OK")||u.contains("ELM327")||u.contains("ELM329")||u.contains("OBDII")||u.contains("OBD II")||u.contains("V1.")||u.contains("AUTO,")||u.contains("ISO ");}
    private String adapterHandshake() throws Exception {
      StringBuilder log=new StringBuilder("Проверка ELM327: ");
      try{while(in!=null&&in.available()>0)in.read();}catch(Exception ignored){}
      String[] cmds={"AT","ATI","ATZ","ATWS","AT"};
      for(String cmd:cmds){String answer=send(cmd);log.append("\n").append(cmd).append(" -> ").append(answer);if(adapterResponds(answer)){send("ATE0");send("ATL0");send("ATS0");send("ATH0");send("ATAT2");return log.append("\nELM327 отвечает; базовая настройка выполнена.").toString();}}
      return log.append("\nНет распознанного ответа адаптера. Проверьте питание, контакт в разъёме и совместимость ELM327.").toString();
    }
    private void checkAdapter(){if(socket==null||!socket.isConnected()){status.setText("Сначала подключитесь к сопряжённому ELM327");return;}status.setText("Проверка адаптера…");worker.execute(()->{try{String diag=adapterHandshake();String dp=send("ATDP");String text="Priora Diagnostic PRO 2.0 — ТЕСТ АДАПТЕРА\n"+new Date()+"\n"+diag+"\nПротокол: "+dp+"\nЕсли ELM отвечает, но ЭБУ молчит, проверяйте линию диагностики, питание ЭБУ и совместимость протокола.";report=text;runOnUiThread(()->{status.setText(adapterResponds(diag)?"Адаптер отвечает":"Адаптер не отвечает");show(text);});}catch(Exception e){runOnUiThread(()->status.setText("Ошибка проверки адаптера: "+e.getMessage()));}});}
    private String verifyEcuConnection() throws Exception {
      if(socket==null||!socket.isConnected()||in==null||out==null){
        BluetoothDevice d=connectedDevice;
        if(d==null&&!paired.isEmpty()&&devices.getSelectedItemPosition()>=0)d=paired.get(devices.getSelectedItemPosition());
        if(d==null)return "Bluetooth-соединение отсутствует и не выбран сопряжённый ELM327.";
        BluetoothSocket fresh=null;
        try{
          BluetoothAdapter.getDefaultAdapter().cancelDiscovery();
          try{fresh=d.createInsecureRfcommSocketToServiceRecord(SPP);fresh.connect();}
          catch(Exception insecureError){try{if(fresh!=null)fresh.close();}catch(Exception ignored){}fresh=d.createRfcommSocketToServiceRecord(SPP);fresh.connect();}
          socket=fresh;connectedDevice=d;in=fresh.getInputStream();out=fresh.getOutputStream();
          logEvent("BT_CONNECTED","RFCOMM автоматически восстановлен для "+d.getName());
          send("ATE0");send("ATL0");send("ATS0");send("ATH0");send("ATAT2");
        }catch(Exception reconnectError){
          try{if(fresh!=null)fresh.close();}catch(Exception ignored){}
          socket=null;in=null;out=null;
          return "Не удалось восстановить Bluetooth-соединение: "+reconnectError.getMessage();
        }
      }
      // Do not use RPM (010C) as the sole ECU liveness test.
      // Some ECU/ELM combinations intermittently omit one PID while answering others.
      // Preserve the current protocol and probe several independent standard requests.
      String identity=send("ATI");
      if(!adapterIdentityValid(identity))
        return "Bluetooth-сокет открыт, но идентификатор ELM327 не подтверждён командой ATI: "+identity;
      String dp=send("ATDP");
      String probes=send("0100\n0101\n0105\n010C\n03");
      boolean ecuAnswered=hasAnyEcuFrame(probes);
      if(ecuAnswered){
        logEvent("ECU_PROBE","ЭБУ ответил хотя бы на один из запросов 0100/0101/0105/010C/03; одиночный NO DATA не блокирует диагностику.");
        return "";
      }
      return "ELM327 отвечает: "+identity+"\nТекущий протокол: "+dp+
        "\nНи один контрольный запрос 0100/0101/0105/010C/03 не вернул распознаваемый ответ ЭБУ. Сырые ответы:\n"+probes+
        "\nДиагностика всё равно должна сохранить эти ответы; отсутствие RPM не доказывает отсутствие связи по всем PID.";
    }
    private boolean hasAnyEcuFrame(String raw){
      if(raw==null)return false;
      for(String line:raw.split("\\r?\\n")){
        String[] parts=line.split("->",2);
        if(parts.length!=2)continue;
        String h=parts[1].toUpperCase(Locale.US).replaceAll("[^0-9A-F]","");
        if(h.matches("(?s).*(41[0-9A-F]{2}[0-9A-F]{2,}|43[0-9A-F]{4,}|47[0-9A-F]{4,}|4A[0-9A-F]{4,}|7F[0-9A-F]{4}).*"))return true;
      }
      return false;
    }
    private void invalidateConnection(String reason){
      liveMonitoring=false;
      BluetoothSocket old=socket; socket=null; in=null; out=null; workingProtocol="";
      try{if(old!=null)old.close();}catch(Exception ignored){}
      logEvent("BT_DISCONNECTED","RFCOMM invalidated: "+reason);
      runOnUiThread(()->status.setText("Bluetooth-соединение потеряно. Переподключитесь к ELM327."));
    }
    private boolean reconnectAndInitialize(String protocol){
      if(recoveringConnection||connectedDevice==null)return false;
      recoveringConnection=true;
      BluetoothSocket fresh=null;
      try{
        logEvent("BT_RECOVERY","Обнаружен разрыв RFCOMM; выполняется автоматическое переподключение.");
        BluetoothAdapter adapter=BluetoothAdapter.getDefaultAdapter();
        if(adapter!=null)adapter.cancelDiscovery();
        try{fresh=connectedDevice.createInsecureRfcommSocketToServiceRecord(SPP);fresh.connect();}
        catch(Exception insecureError){
          try{if(fresh!=null)fresh.close();}catch(Exception ignored){}
          fresh=connectedDevice.createRfcommSocketToServiceRecord(SPP);fresh.connect();
        }
        socket=fresh;in=fresh.getInputStream();out=fresh.getOutputStream();
        Thread.sleep(700);drainInput();
        String reset=send("ATZ");
        Thread.sleep(700);drainInput();
        String identity=send("ATI");
        if(!adapterIdentityValid(identity))throw new IOException("ELM327 не вернул идентификатор после повторного подключения: "+identity);
        send("ATE0");send("ATL0");send("ATS0");send("ATH0");send("ATAT2");
        String p=(protocol==null||protocol.isEmpty())?"0":protocol;
        send("ATSP"+p);
        workingProtocol=protocol==null?"":protocol;
        lastAppError="";
        logEvent("BT_RECOVERED","RFCOMM восстановлен; ATI -> "+identity+"; ATZ -> "+reset+"; протокол -> "+p);
        runOnUiThread(()->status.setText("Bluetooth восстановлен. ELM327 готов к диагностике."));
        return true;
      }catch(Exception recoveryError){
        lastAppError="automatic reconnect: "+recoveryError.getClass().getSimpleName()+": "+recoveryError.getMessage();
        logEvent("BT_RECOVERY_FAILED",lastAppError);
        try{if(fresh!=null)fresh.close();}catch(Exception ignored){}
        BluetoothSocket old=socket;socket=null;in=null;out=null;workingProtocol="";
        try{if(old!=null)old.close();}catch(Exception ignored){}
        runOnUiThread(()->status.setText("ELM327 отключён. Нажмите «Подключиться к ELM327»."));
        return false;
      }finally{recoveringConnection=false;}
    }
    private void drainInput() throws Exception {if(in==null)return;while(in.available()>0){in.read();} }
    private synchronized String send(String commands)throws Exception{
      if(socket==null||!socket.isConnected()||in==null||out==null)
        throw new IOException("Bluetooth RFCOMM закрыт. Переподключите ELM327 перед следующим запросом.");
      StringBuilder all=new StringBuilder();
      for(String c:commands.split("\\r?\\n")){
        c=c.trim();if(c.isEmpty())continue;
        logEvent("TX",c);
        String answer="";
        int maxAttempts=c.startsWith("AT")?1:3;
        for(int attempt=0;attempt<maxAttempts;attempt++){
          ByteArrayOutputStream buf=new ByteArrayOutputStream();
          long started=System.currentTimeMillis();
          boolean promptReceived=false;
          try{
            out.write((c+"\r").getBytes("US-ASCII"));
            out.flush();
          }catch(IOException writeError){
            lastAppError="ELM command "+c+" write failed: "+writeError.getClass().getSimpleName()+": "+writeError.getMessage();
            logEvent("WRITE_ERROR",lastAppError);
            String previousProtocol=workingProtocol;
            invalidateConnection(lastAppError);
            if(!recoveringConnection&&reconnectAndInitialize(previousProtocol)){attempt=-1;continue;}
            throw new IOException(lastAppError,writeError);
          }
          long timeout=(c.equals("ATZ")||c.equals("ATWS"))?8000L:(c.startsWith("AT")?5000L:12000L);
          while(System.currentTimeMillis()-started<timeout){
            if(in.available()>0){
              int x=in.read();
              if(x=='>'){promptReceived=true;break;}
              if(x>=0)buf.write(x);
            }else{
              Thread.sleep(12);
            }
          }
          answer=buf.toString("US-ASCII").replace("\r","\n").trim();
          if(!promptReceived){
            lastAppError="Нет завершающего символа '>' от ELM327 после команды "+c+
              ". Ответ не считается завершённым; дальнейшие команды остановлены, чтобы не перепутать ответы.";
            logEvent("RX_TIMEOUT",c+" => "+(answer.isEmpty()?"(нет данных)":answer)+"; "+lastAppError);
            invalidateConnection(lastAppError);
            throw new IOException(lastAppError);
          }
          String compact=answer.toUpperCase(Locale.US).replaceAll("[^0-9A-F]","");
          boolean pending=compact.matches("(?s).*7F[0-9A-F]{2}78.*");
          if(!pending||attempt==maxAttempts-1)break;
          logEvent("RETRY_PENDING",c+" получил NRC 78 (Response Pending); повтор запроса после завершённого ответа.");
          Thread.sleep(350);
        }
        if(answer.isEmpty())answer="(пустой ответ; prompt получен)";
        logEvent("RX",c+" => "+answer);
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
    private String formatDtc(String x){int a=Integer.parseInt(x.substring(0,1),16);char[] p={'P','C','B','U'};String prefix=""+p[a>>2];int n=((a&3)<<2)|Integer.parseInt(x.substring(1,2),16);return prefix+String.format(Locale.US,"%02d",n)+x.substring(2);}
    private String dtcName(String x){String code=formatDtc(x);Map<String,String> m=new HashMap<>();m.put("P0100","Неисправность цепи измерения расхода воздуха (MAF)");m.put("P0101","Диапазон/характеристика сигнала MAF");m.put("P0115","Неисправность цепи датчика температуры ОЖ");m.put("P0116","Диапазон/характеристика датчика температуры ОЖ");m.put("P0120","Неисправность цепи датчика положения дросселя");m.put("P0130","Неисправность цепи кислородного датчика");m.put("P0171","Слишком бедная смесь");m.put("P0172","Слишком богатая смесь");m.put("P0300","Случайные/множественные пропуски воспламенения");m.put("P0301","Пропуски воспламенения в цилиндре 1");m.put("P0302","Пропуски воспламенения в цилиндре 2");m.put("P0303","Пропуски воспламенения в цилиндре 3");m.put("P0304","Пропуски воспламенения в цилиндре 4");m.put("P0325","Неисправность цепи датчика детонации");m.put("P0336","Датчик коленвала: диапазон/характеристика сигнала вне нормы");m.put("P0340","Неисправность цепи датчика положения распредвала");m.put("P0420","Низкая эффективность каталитического нейтрализатора");m.put("P0443","Неисправность цепи клапана продувки адсорбера");m.put("P0500","Неисправность сигнала скорости автомобиля");m.put("P0507","Обороты холостого хода выше ожидаемых");m.put("P0505","Неисправность системы регулирования холостого хода");m.put("P0601","Ошибка контрольной суммы памяти ЭБУ");m.put("P0700","Запрос системы управления трансмиссией");return m.containsKey(code)?m.get(code):"Стандартный код OBD-II; точное описание зависит от производителя и версии ЭБУ";}
    private void createDeveloperReport(){
      status.setText("Создание технического отчёта…");
      worker.execute(()->{
        StringBuilder b=new StringBuilder();
        b.append("PRIОRA DIAGNOSTIC PRO 2.0 — ТЕХНИЧЕСКИЙ ОТЧЁТ ДЛЯ АНАЛИЗА CHATGPT\n")
         .append("Время: ").append(new Date()).append("\n")
         .append("Android: ").append(Build.VERSION.RELEASE).append(" / SDK ").append(Build.VERSION.SDK_INT).append("\n")
         .append("Версия приложения: ").append(BuildConfig.VERSION_NAME).append(" (build ").append(BuildConfig.VERSION_CODE).append(")").append("\n")
         .append("Bluetooth permission: ").append(Build.VERSION.SDK_INT<31||checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)==PackageManager.PERMISSION_GRANTED?"разрешено":"нет разрешения").append("\n")
         .append("Сопряжённых Bluetooth устройств: ").append(paired.size()).append("\n");
        for(BluetoothDevice d:paired){try{b.append("Устройство: ").append(d.getName()).append(" / ").append(d.getAddress()).append("\n");}catch(Exception e){b.append("Ошибка чтения Bluetooth устройства: ").append(e).append("\n");}}
        b.append("Выбрано: ").append(devices.getSelectedItem()==null?"ничего":devices.getSelectedItem().toString()).append("\n")
         .append("Socket: ").append(socket!=null&&socket.isConnected()?"CONNECTED":"NOT CONNECTED").append("\n")
         .append("Подключённое устройство: ").append(connectedDevice==null?"null":connectedDevice.getName()+" / "+connectedDevice.getAddress()).append("\n")
         .append("Потоки: ").append(in!=null?"InputStream есть":"InputStream null").append(" / ").append(out!=null?"OutputStream есть":"OutputStream null").append("\n")
         .append("Протокол: ").append(workingProtocol.isEmpty()?"не подтверждён":workingProtocol).append("\n")
         .append("Live monitoring: ").append(liveMonitoring).append("\n")
         .append("Последняя ошибка: ").append(lastAppError.isEmpty()?"не записана":lastAppError).append("\n\n");
        if(socket!=null&&socket.isConnected()&&in!=null&&out!=null){
          try{b.append("---- КОРОТКИЙ ОПРОС (КОМАНДЫ ПО ОДНОЙ) ----\n");
          try {
            b.append("ATI -> ").append(send("ATI")).append("\n");
            b.append("ATDP -> ").append(send("ATDP")).append("\n");
            b.append("010C -> ").append(send("010C")).append("\n");
            b.append("03 -> ").append(send("03")).append("\n");
          } catch(Exception pollError) {
            lastAppError="technical report poll: "+pollError.getClass().getName()+": "+pollError.getMessage();
            logEvent("REPORT_POLL_ERROR",lastAppError);
            b.append("Опрос остановлен после ошибки канала; не отправляю команды дальше по закрытому сокету.\nОшибка: ").append(lastAppError).append("\n");
          }}
          catch(Exception e){lastAppError="technical report poll: "+e.getClass().getName()+": "+e.getMessage();b.append("Исключение опроса: ").append(lastAppError).append("\n");}
        }else b.append("Опрос не выполнен: активного Bluetooth socket нет.\n");
        b.append("\n---- ПОСЛЕДНИЙ ОТЧЁТ ПРИЛОЖЕНИЯ ----\n").append(report.isEmpty()?"Отчёт ещё не сформирован.":report)
         .append("\n\nЭтот отчёт показывает состояние приложения и реальные ответы адаптера; не является диагнозом автомобиля.\n\n---- ЖИВОЙ ЖУРНАЛ СОБЫТИЙ ----\n").append(getEventLog());
        developerReport=b.toString();
        runOnUiThread(()->{status.setText("Технический отчёт создан. Нажми «Копировать технический отчёт».");show(developerReport);});
      });
    }
    private void copyEventLog(){String data=getEventLog();ClipboardManager cm=(ClipboardManager)getSystemService(Context.CLIPBOARD_SERVICE);cm.setPrimaryClip(ClipData.newPlainText("Priora Diagnostic PRO live log",data));Toast.makeText(this,"Живой журнал скопирован. Вставь сюда в чат.",Toast.LENGTH_LONG).show();logEvent("USER","Журнал скопирован в буфер обмена");}
    private void copyDeveloperReport(){
      if(developerReport.trim().isEmpty()){status.setText("Сначала нажми «Создать технический отчёт для ChatGPT».");return;}
      ClipboardManager cm=(ClipboardManager)getSystemService(Context.CLIPBOARD_SERVICE);
      cm.setPrimaryClip(ClipData.newPlainText("Priora Diagnostic PRO technical report",developerReport));
      Toast.makeText(this,"Технический отчёт скопирован. Вставь его сюда в чат.",Toast.LENGTH_LONG).show();
    }
    private void show(String s){result.setText(s);}
    private void copyReport(){if(report.trim().isEmpty())report="Отчёт ещё не сформирован. Подключитесь и нажмите «Проверить все ошибки» или «Live Data».";ClipboardManager cm=(ClipboardManager)getSystemService(Context.CLIPBOARD_SERVICE);cm.setPrimaryClip(ClipData.newPlainText("Priora OBD report",report));Toast.makeText(this,"Отчёт скопирован. Можно вставить в чат.",Toast.LENGTH_LONG).show();}
    protected void onDestroy(){drivingRecording=false;liveMonitoring=false;logEvent("LIFECYCLE","onDestroy");super.onDestroy();worker.shutdownNow();try{if(socket!=null)socket.close();}catch(Exception ignored){}}
}