# Payment Gateway System

A working Java Spring Boot payment gateway demo with:

- backend session-based login before dashboard access
- card and UPI payments
- OTP verification before card capture
- payment lookup and listing
- refund request workflow
- configurable refund time limit
- browser-based frontend dashboard
- MySQL database
- Flyway migration history
- Razorpay hosted checkout integration
- mock processor for local demo and tests

## Tech Stack

- Java 21
- Spring Boot 3
- Spring Web
- Spring Data JPA
- MySQL
- H2 Database for tests
- Flyway
- Maven

## Run

```bash
mvn spring-boot:run
```

The application starts on `http://localhost:8080`.

Open `http://localhost:8080` for the frontend dashboard.

The app now stores data in MySQL and tracks schema changes in Flyway's `flyway_schema_history` table.

Default local database configuration:

- database: `mydb`
- host: `localhost:3306`
- username: `root`
- password: `Root`

You can override these with `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD`.

Demo login:

- `admin@payment.local`
- `admin123`

## API Endpoints

### Create payment

`POST /api/payments`

```json
{
  "merchantId": "merchant-demo",
  "amount": 100.00,
  "currency": "INR",
  "paymentMethod": "CARD",
  "cardNumber": "4111111111111111",
  "upiId": null,
  "expiryMonth": "12",
  "expiryYear": "2099",
  "cvv": "123"
}
```

When `payment.processor.mode=razorpay`, this request creates a Razorpay order and opens the hosted checkout popup in the dashboard.

When `payment.processor.mode=mock`, this request creates a payment in `OTP_PENDING` status and sends a mock OTP for local demo.

### Create UPI payment

`POST /api/payments`

```json
{
  "merchantId": "merchant-demo",
  "amount": 100.00,
  "currency": "INR",
  "paymentMethod": "UPI",
  "cardNumber": null,
  "upiId": "demo@upi",
  "expiryMonth": null,
  "expiryYear": null,
  "cvv": null
}
```

### Verify OTP

`POST /api/payments/{paymentId}/otp/verify`

```json
{
  "otp": "123456"
}
```

### Confirm Razorpay payment

`POST /api/payments/{paymentId}/confirm`

```json
{
  "razorpayOrderId": "order_xxx",
  "razorpayPaymentId": "pay_xxx",
  "razorpaySignature": "signature_xxx"
}
```

### Get payment

`GET /api/payments/{paymentId}`

### List payments

`GET /api/payments`

### Request refund

`POST /api/payments/{paymentId}/refund`

```json
{
  "amount": 40.00,
  "requestedByAccountId": "ops-maker",
  "approverAccountId": "ops-checker"
}
```

This project only creates the refund request from the payment side. Approval happens on the other side, so this app never processes the refund itself.
- Customer details are derived automatically from the card number.

Refunds are only allowed within the configured refund window. By default, a payment can be refunded for `24` hours after it was created.

## Notes

- The dashboard is protected by Spring Security session login, so payment APIs are not available until you sign in.
- Local runs now use the mock processor by default through `payment.processor.mode=mock`.
- If you want hosted Razorpay checkout, change `payment.processor.mode=razorpay` in `src/main/resources/application.properties`.
- Create a local `.env` file in the project root with:
  `RAZORPAY_KEY_ID=your_razorpay_key_id`
  `RAZORPAY_KEY_SECRET=your_razorpay_key_secret`
- `.env` is local-only and ignored by Git, and the app imports it via Spring config at startup.
- Hosted Razorpay checkout is prefilled with demo mobile number `9876543210`.
- Tests still use the mock processor through `payment.processor.mode=mock` in `src/test/resources/application.properties`.
- Change `payment.refund.window-hours` in `src/main/resources/application.properties` to adjust the refund cutoff.
- Database schema is managed by SQL migrations in `src/main/resources/db/migration`.
- The Flyway history table records which database versions have been applied.
- Tests run against H2 in MySQL compatibility mode.
- The frontend uses the same backend APIs under `/api/payments`.
