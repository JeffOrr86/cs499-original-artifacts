package com.zybooks.warehouseinventoryapp;

import android.Manifest;
import android.content.DialogInterface;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Bundle;
import android.telephony.SmsManager;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import java.util.List;

public class InventoryActivity extends AppCompatActivity implements InventoryAdapter.OnInventoryActionListener {

    private static final int SMS_PERMISSION_REQUEST_CODE = 200;

    private RecyclerView recyclerView;
    private TextView smsStatusText;
    private InventoryAdapter adapter;
    private DatabaseHelper dbHelper;
    private List<InventoryItem> itemList;
    private FloatingActionButton fabAddItem;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_inventory);

        // Open our database helper so we can pull all warehouse records
        dbHelper = new DatabaseHelper(this);

        // Connect our UI views from the inventory layout
        recyclerView = findViewById(R.id.recyclerViewInventory);
        smsStatusText = findViewById(R.id.smsStatusText);
        fabAddItem = findViewById(R.id.fabAddItem);

        // Set up the vertical list layout for displaying warehouse items
        recyclerView.setLayoutManager(new LinearLayoutManager(this));

        // Pull stored items from SQLite and display them on screen
        loadInventoryData();

        // Update the visual indicator based on current SMS permission status
        updateSmsStatusIndicator();

        // Prompt the user for SMS messaging permission when they reach the dashboard
        requestSmsPermission();

        // Open the dialog to add a new inventory item when tapping the floating button
        fabAddItem.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showAddItemDialog();
            }
        });
    }

    // Refresh the status indicator text and color
    private void updateSmsStatusIndicator() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED) {
            smsStatusText.setText("SMS Alerts: On");
            smsStatusText.setTextColor(Color.parseColor("#008000"));
        } else {
            smsStatusText.setText("SMS Alerts: Off");
            smsStatusText.setTextColor(Color.parseColor("#FF0000"));
        }
    }

    // Query SQLite database for all inventory rows and push them to our adapter
    private void loadInventoryData() {
        itemList = dbHelper.getAllInventoryItems();
        if (adapter == null) {
            adapter = new InventoryAdapter(itemList, this);
            recyclerView.setAdapter(adapter);
        } else {
            adapter.updateList(itemList);
        }
    }

    // Ask the user for permission to send text messages
    private void requestSmsPermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.SEND_SMS}, SMS_PERMISSION_REQUEST_CODE);
        }
    }

    // Handle the user granting or denying SMS permissions
    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == SMS_PERMISSION_REQUEST_CODE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                Toast.makeText(this, "SMS alerts enabled for low stock", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "SMS alerts disabled. App will continue to work normally.", Toast.LENGTH_LONG).show();
            }
            updateSmsStatusIndicator();
        }
    }

    // Display a pop up form so warehouse workers can input a new product
    private void showAddItemDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        LayoutInflater inflater = getLayoutInflater();
        View dialogView = inflater.inflate(R.layout.dialog_add_item, null);
        builder.setView(dialogView);

        EditText editName = dialogView.findViewById(R.id.editDialogName);
        EditText editSku = dialogView.findViewById(R.id.editDialogSku);
        EditText editQty = dialogView.findViewById(R.id.editDialogQuantity);
        EditText editLoc = dialogView.findViewById(R.id.editDialogLocation);

        builder.setTitle("Add Warehouse Item");
        builder.setPositiveButton("Save", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                String name = editName.getText().toString().trim();
                String sku = editSku.getText().toString().trim();
                String qtyStr = editQty.getText().toString().trim();
                String location = editLoc.getText().toString().trim();

                // Make sure no fields are left blank
                if (name.isEmpty() || sku.isEmpty() || qtyStr.isEmpty() || location.isEmpty()) {
                    Toast.makeText(InventoryActivity.this, "Please fill out all fields", Toast.LENGTH_SHORT).show();
                    return;
                }

                int quantity = Integer.parseInt(qtyStr);
                dbHelper.insertItem(name, sku, quantity, location);
                loadInventoryData();
                Toast.makeText(InventoryActivity.this, "Item added to inventory", Toast.LENGTH_SHORT).show();
            }
        });

        builder.setNegativeButton("Cancel", null);
        builder.create().show();
    }

    // Increment item count in SQLite when plus button is tapped
    @Override
    public void onIncrement(InventoryItem item, int position) {
        int newQty = item.getQuantity() + 1;
        dbHelper.updateQuantity(item.getId(), newQty);
        item.setQuantity(newQty);
        adapter.notifyItemChanged(position);
    }

    // Decrement item count in SQLite and check if stock hits zero
    @Override
    public void onDecrement(InventoryItem item, int position) {
        if (item.getQuantity() > 0) {
            int newQty = item.getQuantity() - 1;
            dbHelper.updateQuantity(item.getId(), newQty);
            item.setQuantity(newQty);
            adapter.notifyItemChanged(position);

            // Trigger an alert if an item completely runs out of stock
            if (newQty == 0) {
                triggerZeroStockAlert(item);
            }
        } else {
            Toast.makeText(this, "Quantity cannot drop below zero", Toast.LENGTH_SHORT).show();
        }
    }

    // Confirm and remove a product from the database
    @Override
    public void onDelete(InventoryItem item, int position) {
        new AlertDialog.Builder(this)
                .setTitle("Delete Item")
                .setMessage("Are you sure you want to remove " + item.getName() + " from inventory?")
                .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        dbHelper.deleteItem(item.getId());
                        loadInventoryData();
                        Toast.makeText(InventoryActivity.this, "Item removed", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // Send an SMS notification to the manager if permission is granted
    private void triggerZeroStockAlert(InventoryItem item) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED) {
            try {
                SmsManager smsManager = SmsManager.getDefault();
                String alertMessage = "WAREHOUSE ALERT: " + item.getName() + " (SKU: " + item.getSku() + ") is out of stock!";
                smsManager.sendTextMessage("5554", null, alertMessage, null, null);
                Toast.makeText(this, "Stock hit zero! SMS alert sent to manager.", Toast.LENGTH_LONG).show();
            } catch (Exception e) {
                Toast.makeText(this, "Item reached zero stock. SMS failed to send.", Toast.LENGTH_SHORT).show();
            }
        } else {
            Toast.makeText(this, "Item reached zero stock. SMS notifications are off.", Toast.LENGTH_LONG).show();
        }
    }
}
