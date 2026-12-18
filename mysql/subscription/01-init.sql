CREATE DATABASE IF NOT EXISTS subscription_service;
USE subscription_service;

CREATE TABLE IF NOT EXISTS plans (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    plan_name VARCHAR(255) NOT NULL,
    price DOUBLE NOT NULL
);

CREATE TABLE IF NOT EXISTS plansubscribe (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id INT NOT NULL,
    plan_id BIGINT,
    subscribed_date DATE,
    is_active BOOLEAN DEFAULT TRUE,
    FOREIGN KEY (plan_id) REFERENCES plans(id)
);

INSERT INTO plans (plan_name, price)
SELECT 'Basic Plan', 499.99
WHERE NOT EXISTS (SELECT 1 FROM plans);

INSERT INTO plans (plan_name, price)
SELECT 'Standard Plan', 799.99
WHERE (SELECT COUNT(*) FROM plans) = 1;

INSERT INTO plans (plan_name, price)
SELECT 'Premium Plan', 1199.99
WHERE (SELECT COUNT(*) FROM plans) <= 2;
