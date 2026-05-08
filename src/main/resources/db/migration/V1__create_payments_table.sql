create table if not exists payments (
    id varchar(255) primary key,
    merchant_id varchar(255) not null,
    customer_email varchar(255) not null,
    amount decimal(19, 2) not null,
    refunded_amount decimal(19, 2) not null default 0.00,
    pending_refund_amount decimal(19, 2),
    currency varchar(3) not null,
    payment_method varchar(255) not null,
    masked_card_number varchar(255),
    masked_upi_id varchar(255),
    status varchar(255) not null,
    processor_reference varchar(255) not null,
    message varchar(255) not null,
    otp_code varchar(255),
    otp_expires_at datetime(6),
    otp_verified_at datetime(6),
    refund_requested_by_account_id varchar(255),
    refund_approver_account_id varchar(255),
    refund_requested_at datetime(6),
    created_at datetime(6) not null,
    updated_at datetime(6) not null
) engine=InnoDB;

create index idx_payments_created_at on payments (created_at);
create index idx_payments_status on payments (status);
