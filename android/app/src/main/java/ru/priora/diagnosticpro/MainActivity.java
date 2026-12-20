package ru.priora.diagnosticpro;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.*;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;

public class MainActivity extends Activity {
    private static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private BluetoothSocket socket;
    private InputStream in;
    private OutputStream out;
    private Spinner deviceSpinner;
    private TextView status, output;
    private EditText command;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private List<BluetoothDevice> paired = new ArrayList<>();

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        buildUi();
        if (Build.VERSION.SDK_INT >= 31 && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, 10);
        refreshDevices();
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(24,24,24,24);
        scroll.addView(root);
        TextView title = new TextView(this); title.setText("Priora Diagnostic PRO"); title.setTextSize(25); root.addView(title);
        TextView sub = new TextView(this); sub.setText("Диагностика через ELM327 • OBD-II"); sub.setTextSize(15); root.addView(sub);
        status = new TextView(this); status.setText("Статус: адаптер не подключён"); root.addView(status);
        deviceSpinner = new Spinner(this); root.addView(deviceSpinner);
        Button refresh = new Button(this); refresh.setText("Обновить Bluetooth-устройства"); refresh.setOnClickListener(v -> refreshDevices()); root.addView(refresh);
        Button connect = new Button(this); connect.setText("Подключиться к ELM327"); connect.setOnClickListener(v -> connectSelected()); root.addView(connect);
        addButton(root, "Определить адаптер / ECU", "ATI\nAT@1\n0100");
        addButton(root, "Ошибки двигателя (Mode 03)", "03");
        addButton(root, "Ожидающие ошибки (Mode 07)", "07");
        addButton(root, "Стереть ошибки (Mode 04)", "04");
        addButton(root, "Live Data — основные параметры", "0105\n010C\n010D\n0111\n0104\n010F\n0110");
        LinearLayout row = new LinearLayout(this);
        command = new EditText(this); command.setSingleLine(true); command.setHint("OBD-команда, например 010C"); row.addView(command, new LinearLayout.LayoutParams(0,-2,1));
        Button send = new Button(this); send.setText("Отправить"); send.setOnClickListener(v -> runCommand(command.getText().toString())); row.addView(send); root.addView(row);
        output = new TextView(this); output.setTextIsSelectable(true); output.setText("Ответы адаптера появятся здесь."); output.setTextSize(14); root.addView(output);
        setContentView(scroll);
    }
    private void addButton(LinearLayout root, String text, String cmd) {
        Button b = new Button(this); b.setText(text); b.setOnClickListener(v -> runCommand(cmd)); root.addView(b);
    }
    private void refreshDevices() {
        BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
        if (a == null) { status.setText("Bluetooth отсутствует на устройстве"); return; }
        if (Build.VERSION.SDK_INT >= 31 && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) { requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT},10); return; }
        paired = new ArrayList<>(a.getBondedDevices());
        List<String> names = new ArrayList<>();
        for (BluetoothDevice d: paired) names.add(d.getName()+" — "+d.getAddress());
        if (names.isEmpty()) names.add("Сначала сопрягите ELM327 в настройках Bluetooth Android");
        deviceSpinner.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, names));
    }
    private void connectSelected() {
        if (paired.isEmpty()) { status.setText("Нет сопряжённых устройств. Сопрягите ELM327 в системных настройках Bluetooth."); return; }
        BluetoothDevice d = paired.get(deviceSpinner.getSelectedItemPosition());
        status.setText("Подключение к "+d.getName()+"…");
        worker.execute(() -> {
            try {
                BluetoothAdapter.getDefaultAdapter().cancelDiscovery();
                BluetoothSocket s = d.createRfcommSocketToServiceRecord(SPP); s.connect();
                socket=s; in=s.getInputStream(); out=s.getOutputStream();
                String init = sendRaw("ATZ\nATE0\nATL0\nATS0\nATH0\nATSP0\n0100");
                runOnUiThread(() -> { status.setText("Подключено: "+d.getName()); output.setText("Инициализация ELM327\n"+init); });
            } catch(Exception e) { runOnUiThread(() -> status.setText("Ошибка соединения: "+e.getMessage())); }
        });
    }
    private void runCommand(String cmd) {
        if (socket==null || !socket.isConnected()) { status.setText("Сначала подключитесь к ELM327"); return; }
        worker.execute(() -> {
            try {
                String response=sendRaw(cmd);
                runOnUiThread(() -> output.setText("Команда: "+cmd+"\nОтвет:\n"+response+"\n\n"+decode(cmd,response)));
            } catch(Exception e) { runOnUiThread(() -> status.setText("Ошибка обмена: "+e.getMessage())); }
        });
    }
    private String sendRaw(String commands) throws Exception {
        StringBuilder all=new StringBuilder();
        for(String c: commands.split("\\n")) {
            c=c.trim(); if(c.isEmpty()) continue;
            out.write((c+"\r").getBytes("US-ASCII")); out.flush();
            ByteArrayOutputStream buf=new ByteArrayOutputStream(); long end=System.currentTimeMillis()+2500;
            while(System.currentTimeMillis()<end) {
                if(in.available()>0) { int b=in.read(); if(b=='>') break; if(b>=0) buf.write(b); }
                else Thread.sleep(30);
            }
            all.append(c).append(" → ").append(buf.toString("US-ASCII").trim()).append("\n");
        }
        return all.toString();
    }
    private String decode(String cmd, String raw) {
        String hex=raw.replaceAll("[^0-9A-Fa-f]","").toUpperCase(Locale.US);
        StringBuilder b=new StringBuilder("Расшифровка стандартных PID:\n");
        try {
            if(cmd.contains("0105")) { int i=hex.indexOf("4105"); if(i>=0&&hex.length()>i+6)b.append("Температура ОЖ: ").append(Integer.parseInt(hex.substring(i+4,i+6),16)-40).append(" °C\n"); }
            if(cmd.contains("010C")) { int i=hex.indexOf("410C"); if(i>=0&&hex.length()>i+8){int v=Integer.parseInt(hex.substring(i+4,i+8),16);b.append("Обороты: ").append(v/4).append(" rpm\n");} }
            if(cmd.contains("010D")) { int i=hex.indexOf("410D"); if(i>=0&&hex.length()>i+6)b.append("Скорость: ").append(Integer.parseInt(hex.substring(i+4,i+6),16)).append(" км/ч\n"); }
            if(cmd.contains("0111")) { int i=hex.indexOf("4111"); if(i>=0&&hex.length()>i+6)b.append("Положение дросселя: ").append(Integer.parseInt(hex.substring(i+4,i+6),16)*100/255).append("%\n"); }
        } catch(Exception ignored) {}
        return b.toString();
    }
    @Override protected void onDestroy() { super.onDestroy(); worker.shutdownNow(); try { if(socket!=null) socket.close(); } catch(Exception ignored){} }
}
