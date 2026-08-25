// Virtual ATM Logic and API Integration

const API_BASE = '/api';

// State variables
let currentScreen = 'welcome';
let activeCard = '';
let activeHolder = '';
let activeBalance = 0;
let pinBuffer = '';
let amountBuffer = '';
let pinChangeState = 'old'; // 'old', 'new', 'confirm'
let tempOldPin = '';
let tempNewPin = '';

// DOM Elements
const views = {
    welcome: document.getElementById('view-welcome'),
    pinEntry: document.getElementById('view-pin-entry'),
    mainMenu: document.getElementById('view-main-menu'),
    balance: document.getElementById('view-balance'),
    withdraw: document.getElementById('view-withdraw'),
    customWithdraw: document.getElementById('view-custom-withdraw'),
    deposit: document.getElementById('view-deposit'),
    changePin: document.getElementById('view-change-pin'),
    transactions: document.getElementById('view-transactions'),
    processing: document.getElementById('view-processing'),
    dispense: document.getElementById('view-dispense'),
    blocked: document.getElementById('view-blocked'),
    thankYou: document.getElementById('view-thank-you')
};

// Controls
const demoCardsSelect = document.getElementById('demo-cards');
const manualCardInput = document.getElementById('manual-card');
const btnInsertCard = document.getElementById('btn-insert-card');
const atmScreenContainer = document.getElementById('atm-screen');
const toastEl = document.getElementById('toast');

// Physical slots and lights
const cardSlot = document.getElementById('physical-card-slot');
const cardSlotLed = document.getElementById('card-slot-led');
const cashSlot = document.getElementById('physical-cash-slot');
const cashActionHint = document.getElementById('cash-action-hint');
const receiptSlot = document.getElementById('physical-receipt-slot');
const receiptActionHint = document.getElementById('receipt-action-hint');
const printedReceiptPaper = document.getElementById('printed-receipt');
const receiptBodyContent = document.getElementById('receipt-body-content');

// Values displaying
const pinAttemptsWarning = document.getElementById('pin-attempts-warning');
const pinHolderName = document.getElementById('pin-holder-name');
const menuHolderName = document.getElementById('menu-holder-name');
const balanceValue = document.getElementById('balance-value');
const balanceCardNum = document.getElementById('balance-card-num');
const withdrawAmountVal = document.getElementById('withdraw-amount-val');
const withdrawValidationMsg = document.getElementById('withdraw-validation-msg');
const depositAmountVal = document.getElementById('deposit-amount-val');
const depositValidationMsg = document.getElementById('deposit-validation-msg');
const statementTableBody = document.querySelector('#statement-table tbody');
const blockedMsgText = document.getElementById('blocked-msg-text');

// Initialize events
document.addEventListener('DOMContentLoaded', () => {
    setupKeypad();
    setupSideButtons();
    setupPhysicalKeyboard();
    
    // Insert Card Button Action
    btnInsertCard.addEventListener('click', insertCardAction);
    
    // Slots Click Handler (Pull Cash/Receipt)
    cashSlot.addEventListener('click', retrieveCash);
    printedReceiptPaper.addEventListener('click', retrieveReceipt);
});

// Toast notification helper
function showToast(message, duration = 3500) {
    toastEl.textContent = message;
    toastEl.classList.add('show');
    setTimeout(() => {
        toastEl.classList.remove('show');
    }, duration);
}

// REST API Request utility
async function callApi(endpoint, data = {}) {
    try {
        const response = await fetch(`${API_BASE}${endpoint}`, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify(data)
        });
        if (!response.ok) {
            const errBody = await response.json();
            throw new Error(errBody.message || 'Server error');
        }
        return await response.json();
    } catch (err) {
        console.error("API Call error:", err);
        showToast(err.message || 'Failed to connect to backend server.');
        return { status: 'error', message: err.message };
    }
}

// Transition view helper
function showView(screenKey) {
    currentScreen = screenKey;
    Object.keys(views).forEach(key => {
        if (views[key]) {
            views[key].classList.remove('active');
        }
    });
    
    const targetView = views[screenKey];
    if (targetView) {
        targetView.classList.add('active');
    }
}

// CARD SLOW ACTIONS
async function insertCardAction() {
    if (activeCard) {
        showToast("A card is already inserted in the reader.");
        return;
    }

    let cardNum = manualCardInput.value.trim();
    if (!cardNum) {
        cardNum = demoCardsSelect.value;
    }

    if (cardNum.length !== 16 || !/^\d+$/.test(cardNum)) {
        showToast("Please enter a valid 16-digit debit card number.");
        return;
    }

    showView('processing');
    
    // Card slide physical animation
    cardSlot.classList.add('inserted');
    cardSlotLed.className = 'slot-led green';
    
    setTimeout(async () => {
        const res = await callApi('/card/insert', { cardNumber: cardNum });
        if (res.status === 'success') {
            activeCard = cardNum;
            activeHolder = res.holder;
            
            // Go to PIN Entry view
            pinBuffer = '';
            updatePinDots();
            pinHolderName.textContent = `Holder: ${activeHolder}`;
            pinAttemptsWarning.textContent = `${res.attemptsLeft} attempts remaining.`;
            pinAttemptsWarning.style.color = res.attemptsLeft === 1 ? '#ff3c70' : '#ffb800';
            
            showView('pinEntry');
            document.getElementById('card-action-text').textContent = "Card is secured in terminal";
        } else if (res.status === 'blocked') {
            activeCard = cardNum;
            cardSlotLed.className = 'slot-led red';
            blockedMsgText.textContent = res.message || "This card has been blocked.";
            showView('blocked');
            document.getElementById('card-action-text').textContent = "Card blocked by terminal";
        } else {
            // Eject immediately on validation error
            cardSlot.classList.remove('inserted');
            cardSlotLed.className = 'slot-led';
            showView('welcome');
            showToast(res.message || "Card not recognized.");
        }
    }, 1000);
}

function ejectCard() {
    showView('processing');
    
    setTimeout(async () => {
        await callApi('/card/eject', { cardNumber: activeCard });
        
        // Physical card eject animation
        cardSlot.classList.remove('inserted');
        cardSlotLed.className = 'slot-led';
        
        activeCard = '';
        activeHolder = '';
        activeBalance = 0;
        pinBuffer = '';
        amountBuffer = '';
        
        showView('thankYou');
        document.getElementById('card-action-text').textContent = "Click to insert card";
        
        setTimeout(() => {
            if (currentScreen === 'thankYou') {
                showView('welcome');
                manualCardInput.value = '';
            }
        }, 3000);
    }, 1000);
}

// PIN DOTS UPDATER
function updatePinDots() {
    for (let i = 1; i <= 4; i++) {
        const dot = document.getElementById(`dot-${i}`);
        if (dot) {
            if (i <= pinBuffer.length) {
                dot.classList.add('filled');
            } else {
                dot.classList.remove('filled');
            }
        }
    }
}

// PIN CHANGE DOTS UPDATER
function updatePinChangeDots() {
    for (let i = 1; i <= 4; i++) {
        const dot = document.getElementById(`cp-dot-${i}`);
        if (dot) {
            if (i <= pinBuffer.length) {
                dot.classList.add('filled');
            } else {
                dot.classList.remove('filled');
            }
        }
    }
}

// KEYPAD SETUP
function setupKeypad() {
    const keys = document.querySelectorAll('.key-btn[data-key]');
    keys.forEach(key => {
        key.addEventListener('click', () => {
            const val = key.getAttribute('data-key');
            handleInputChar(val);
        });
    });

    document.getElementById('key-cancel').addEventListener('click', handleCancelKey);
    document.getElementById('key-clear').addEventListener('click', handleClearKey);
    document.getElementById('key-enter').addEventListener('click', handleEnterKey);
}

// PHYSICAL KEYBOARD SHORTCUTS
function setupPhysicalKeyboard() {
    document.addEventListener('keydown', (e) => {
        if (e.target.tagName === 'INPUT' || e.target.tagName === 'SELECT') {
            return; // Ignore if user is typing manually in inputs
        }
        
        if (e.key >= '0' && e.key <= '9') {
            handleInputChar(e.key);
        } else if (e.key === 'Backspace' || e.key === 'Delete') {
            handleClearKey();
        } else if (e.key === 'Enter') {
            handleEnterKey();
        } else if (e.key === 'Escape') {
            handleCancelKey();
        }
    });
}

function handleInputChar(char) {
    if (currentScreen === 'pinEntry') {
        if (pinBuffer.length < 4) {
            pinBuffer += char;
            updatePinDots();
        }
    } else if (currentScreen === 'changePin') {
        if (pinBuffer.length < 4) {
            pinBuffer += char;
            updatePinChangeDots();
        }
    } else if (currentScreen === 'customWithdraw') {
        if (amountBuffer.length < 5) { // Limit to $99,990
            amountBuffer += char;
            withdrawAmountVal.textContent = formatNumberWithCommas(amountBuffer);
        }
    } else if (currentScreen === 'deposit') {
        if (amountBuffer.length < 6) { // Limit to $999,999
            amountBuffer += char;
            depositAmountVal.textContent = formatNumberWithCommas(amountBuffer);
        }
    }
}

function handleClearKey() {
    if (currentScreen === 'pinEntry') {
        pinBuffer = '';
        updatePinDots();
    } else if (currentScreen === 'changePin') {
        pinBuffer = '';
        updatePinChangeDots();
    } else if (currentScreen === 'customWithdraw') {
        amountBuffer = '';
        withdrawAmountVal.textContent = '0';
    } else if (currentScreen === 'deposit') {
        amountBuffer = '';
        depositAmountVal.textContent = '0';
    }
}

function handleCancelKey() {
    if (currentScreen === 'welcome') return;
    
    if (currentScreen === 'pinEntry' || currentScreen === 'blocked') {
        ejectCard();
    } else {
        // Go back to main menu
        pinBuffer = '';
        amountBuffer = '';
        showView('mainMenu');
    }
}

async function handleEnterKey() {
    if (currentScreen === 'pinEntry') {
        if (pinBuffer.length !== 4) {
            showToast("Please enter a 4-digit PIN.");
            return;
        }
        
        showView('processing');
        const res = await callApi('/card/verify-pin', { cardNumber: activeCard, pin: pinBuffer });
        
        if (res.status === 'success') {
            activeHolder = res.holder;
            menuHolderName.textContent = activeHolder.toUpperCase();
            showView('mainMenu');
            showToast(`Welcome back, ${activeHolder}!`);
        } else if (res.status === 'blocked') {
            cardSlotLed.className = 'slot-led red';
            blockedMsgText.textContent = res.message;
            showView('blocked');
        } else {
            pinBuffer = '';
            updatePinDots();
            showView('pinEntry');
            pinAttemptsWarning.textContent = res.message;
            pinAttemptsWarning.style.color = '#ff3c70';
        }
    } else if (currentScreen === 'changePin') {
        processPinChangeCycle();
    } else if (currentScreen === 'customWithdraw') {
        triggerCustomWithdrawal();
    } else if (currentScreen === 'deposit') {
        triggerDeposit();
    }
}

function formatNumberWithCommas(str) {
    if (!str) return '0';
    const num = parseInt(str, 10);
    return num.toLocaleString();
}

// SIDE BUTTONS HANDLING
function setupSideButtons() {
    const sideButtons = document.querySelectorAll('.side-btn');
    sideButtons.forEach(btn => {
        btn.addEventListener('click', () => {
            const side = btn.getAttribute('data-side');
            const idx = parseInt(btn.getAttribute('data-index'), 10);
            handleSideButtonClick(side, idx);
        });
    });
}

function handleSideButtonClick(side, idx) {
    if (currentScreen === 'mainMenu') {
        if (side === 'left') {
            if (idx === 1) fetchBalance();
            else if (idx === 2) showView('withdraw');
            else if (idx === 3) startPinChangeFlow();
        } else if (side === 'right') {
            if (idx === 1) fetchTransactions();
            else if (idx === 2) startDepositFlow();
            else if (idx === 3) ejectCard();
        }
    } else if (currentScreen === 'pinEntry') {
        if (side === 'right' && idx === 4) {
            ejectCard();
        }
    } else if (currentScreen === 'balance') {
        if (side === 'left' && idx === 1) {
            showView('mainMenu');
        } else if (side === 'right' && idx === 1) {
            printReceiptFlow("BALANCE_INQUIRY", 0, `Query Balance: $${activeBalance.toFixed(2)}`);
        }
    } else if (currentScreen === 'withdraw') {
        if (side === 'left') {
            if (idx === 1) triggerWithdrawal(20);
            else if (idx === 2) triggerWithdrawal(50);
            else if (idx === 3) triggerWithdrawal(100);
            else if (idx === 4) {
                amountBuffer = '';
                withdrawAmountVal.textContent = '0';
                withdrawValidationMsg.textContent = 'Use PIN pad below to type amount.';
                showView('customWithdraw');
            }
        } else if (side === 'right') {
            if (idx === 1) triggerWithdrawal(200);
            else if (idx === 2) triggerWithdrawal(500);
            else if (idx === 3) showView('mainMenu');
        }
    } else if (currentScreen === 'customWithdraw') {
        if (side === 'left') {
            if (idx === 1) handleClearKey();
            else if (idx === 2) showView('mainMenu');
        } else if (side === 'right') {
            if (idx === 1) triggerCustomWithdrawal();
        }
    } else if (currentScreen === 'deposit') {
        if (side === 'left') {
            if (idx === 1) handleClearKey();
            else if (idx === 2) showView('mainMenu');
        } else if (side === 'right') {
            if (idx === 1) triggerDeposit();
        }
    } else if (currentScreen === 'changePin') {
        if (side === 'left' && idx === 1) {
            showView('mainMenu');
        }
    } else if (currentScreen === 'transactions') {
        if (side === 'left' && idx === 1) {
            showView('mainMenu');
        } else if (side === 'right' && idx === 1) {
            printReceiptFlow("MINI_STATEMENT", 0, "Last 5 Transactions Log");
        }
    } else if (currentScreen === 'blocked') {
        if (side === 'left' && idx === 1) {
            ejectCard();
        }
    }
}

// 1. BALANCE FLOW
async function fetchBalance() {
    showView('processing');
    const res = await callApi('/account/balance', { cardNumber: activeCard });
    
    if (res.status === 'success') {
        activeBalance = res.balance;
        balanceValue.textContent = `$${activeBalance.toLocaleString(undefined, {minimumFractionDigits: 2, maximumFractionDigits: 2})}`;
        balanceCardNum.textContent = `**** **** **** ${activeCard.slice(-4)}`;
        showView('balance');
    } else {
        showView('mainMenu');
    }
}

// 2. WITHDRAWAL FLOWS
async function triggerWithdrawal(amount) {
    showView('processing');
    
    const res = await callApi('/account/withdraw', { cardNumber: activeCard, amount: amount });
    if (res.status === 'success') {
        activeBalance = res.newBalance;
        dispenseCashVisuals(amount);
    } else {
        showToast(res.message);
        showView('mainMenu');
    }
}

function triggerCustomWithdrawal() {
    if (!amountBuffer) {
        withdrawValidationMsg.textContent = "Please enter an amount.";
        return;
    }
    const val = parseInt(amountBuffer, 10);
    if (val <= 0) {
        withdrawValidationMsg.textContent = "Please enter an amount greater than $0.";
        return;
    }
    if (val % 10 !== 0) {
        withdrawValidationMsg.textContent = "Amount must be in multiples of $10.";
        return;
    }
    triggerWithdrawal(val);
}

// Dispense cash UI animation
function dispenseCashVisuals(amount) {
    showView('dispense');
    
    // Setup cash display value on bills
    const bills = document.querySelectorAll('#dispensed-bills .bill');
    bills.forEach(bill => {
        bill.textContent = `$${Math.min(100, amount)}`;
    });

    // Open shutter and slide cash out
    cashSlot.classList.add('open');
    setTimeout(() => {
        cashSlot.classList.add('dispensed');
        cashActionHint.classList.remove('opacity-zero');
        
        // Print transaction receipt automatically too
        printReceiptFlow("WITHDRAWAL", amount, `Cash Debited: $${amount.toFixed(2)}`);
    }, 600);
}

function retrieveCash() {
    if (!cashSlot.classList.contains('dispensed')) return;
    
    // Animate cash grab
    const bills = document.getElementById('dispensed-bills');
    bills.style.transform = 'translateX(-50%) translateY(-200px) scale(0.2)';
    bills.style.opacity = '0';
    
    showToast("Cash collected successfully!");
    cashActionHint.classList.add('opacity-zero');
    
    setTimeout(() => {
        cashSlot.classList.remove('dispensed', 'open');
        bills.style.transform = '';
        bills.style.opacity = '';
        
        showView('mainMenu');
    }, 800);
}

// 3. DEPOSIT FLOW
function startDepositFlow() {
    amountBuffer = '';
    depositAmountVal.textContent = '0';
    depositValidationMsg.textContent = 'Insert cash envelopes into the terminal and confirm.';
    showView('deposit');
}

async function triggerDeposit() {
    if (!amountBuffer) {
        depositValidationMsg.textContent = "Please enter a deposit amount.";
        return;
    }
    
    const amount = parseInt(amountBuffer, 10);
    if (amount <= 0) {
        depositValidationMsg.textContent = "Please enter an amount greater than $0.";
        return;
    }
    
    showView('processing');
    const res = await callApi('/account/deposit', { cardNumber: activeCard, amount: amount });
    
    if (res.status === 'success') {
        activeBalance = res.newBalance;
        showToast("Deposit completed successfully!");
        
        // Automatically print receipt
        printReceiptFlow("DEPOSIT", amount, `Cash Credited: $${amount.toFixed(2)}`);
        
        showView('thankYou');
        setTimeout(() => {
            if (currentScreen === 'thankYou') {
                showView('mainMenu');
            }
        }, 3000);
    } else {
        showToast(res.message);
        showView('mainMenu');
    }
}

// 4. CHANGE PIN FLOW
function startPinChangeFlow() {
    pinChangeState = 'old';
    pinBuffer = '';
    updatePinChangeDots();
    document.getElementById('pin-change-prompt').textContent = "Enter current 4-digit PIN:";
    document.getElementById('pin-change-msg').textContent = "Enter credentials using PIN Pad.";
    showView('changePin');
}

async function processPinChangeCycle() {
    if (pinBuffer.length !== 4) {
        showToast("PIN code must be 4 digits.");
        return;
    }

    if (pinChangeState === 'old') {
        tempOldPin = pinBuffer;
        pinBuffer = '';
        updatePinChangeDots();
        pinChangeState = 'new';
        document.getElementById('pin-change-prompt').textContent = "Enter NEW 4-digit PIN:";
        document.getElementById('pin-change-msg').textContent = "Select a secure, hard-to-guess code.";
    } else if (pinChangeState === 'new') {
        tempNewPin = pinBuffer;
        pinBuffer = '';
        updatePinChangeDots();
        pinChangeState = 'confirm';
        document.getElementById('pin-change-prompt').textContent = "Confirm NEW 4-digit PIN:";
        document.getElementById('pin-change-msg').textContent = "Re-type new PIN code.";
    } else if (pinChangeState === 'confirm') {
        if (pinBuffer !== tempNewPin) {
            showToast("New PIN codes do not match. Restarting process.");
            startPinChangeFlow();
            return;
        }

        showView('processing');
        const res = await callApi('/account/change-pin', {
            cardNumber: activeCard,
            oldPin: tempOldPin,
            newPin: tempNewPin
        });

        if (res.status === 'success') {
            showToast("PIN changed successfully! Please log in again.");
            ejectCard();
        } else {
            showToast(res.message);
            startPinChangeFlow();
        }
    }
}

// 5. TRANSACTION HISTORY
async function fetchTransactions() {
    showView('processing');
    const res = await callApi('/account/transactions', { cardNumber: activeCard });
    
    if (res.status === 'success') {
        statementTableBody.innerHTML = '';
        if (res.transactions.length === 0) {
            statementTableBody.innerHTML = '<tr><td colspan="3" class="text-center">No transactions on record.</td></tr>';
        } else {
            res.transactions.forEach(t => {
                const tr = document.createElement('tr');
                
                // Add conditional status colors
                let typeClass = 'type-withdraw';
                if (t.type === 'DEPOSIT') typeClass = 'type-deposit';
                else if (t.type === 'PIN_CHANGE') typeClass = 'type-pin';
                
                tr.innerHTML = `
                    <td class="${typeClass}">${t.type}</td>
                    <td>$${t.amount.toFixed(2)}</td>
                    <td>${t.description}</td>
                `;
                statementTableBody.appendChild(tr);
            });
        }
        showView('transactions');
    } else {
        showView('mainMenu');
    }
}

// 6. PRINT RECEIPT LOGIC
function printReceiptFlow(actionType, amount, detailsText) {
    const timestamp = new Date().toLocaleString();
    let bodyHtml = `
        <p>DATE: ${timestamp}</p>
        <p>CARD: **** **** **** ${activeCard.slice(-4)}</p>
        <p>HOLDER: ${activeHolder.toUpperCase()}</p>
        <p>-------------------------</p>
        <p>TX TYPE: ${actionType}</p>
        <p>DETAILS: ${detailsText}</p>
    `;
    
    if (actionType === 'WITHDRAWAL' || actionType === 'DEPOSIT') {
        bodyHtml += `<p>TX AMOUNT: $${amount.toFixed(2)}</p>`;
    }
    
    bodyHtml += `
        <p>-------------------------</p>
        <p>AVAIL BAL: $${activeBalance.toFixed(2)}</p>
    `;

    receiptBodyContent.innerHTML = bodyHtml;
    
    // Trigger print animation
    receiptSlot.classList.add('printing');
    receiptActionHint.classList.remove('opacity-zero');
}

function retrieveReceipt() {
    if (!receiptSlot.classList.contains('printing')) return;
    
    // Animate pulling receipt out
    printedReceiptPaper.style.transform = 'translateY(150px) scale(0.3)';
    printedReceiptPaper.style.opacity = '0';
    
    showToast("Receipt retrieved.");
    receiptActionHint.classList.add('opacity-zero');
    
    setTimeout(() => {
        receiptSlot.classList.remove('printing');
        printedReceiptPaper.style.transform = '';
        printedReceiptPaper.style.opacity = '';
    }, 800);
}
