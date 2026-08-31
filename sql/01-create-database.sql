CREATE DATABASE restaurant_management
  DEFAULT CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;

-- 首次执行前，请将 change_me_before_running 替换为你自己的本机开发密码。
-- 密码不要提交到 Git；Java 端密码填写在被忽略的 application-local.yml 中。
CREATE USER 'restaurant_app'@'localhost' IDENTIFIED BY 'change_me_before_running';
GRANT ALL PRIVILEGES ON restaurant_management.* TO 'restaurant_app'@'localhost';
FLUSH PRIVILEGES;
