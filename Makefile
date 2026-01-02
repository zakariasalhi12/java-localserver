APP_NAME := java-localserver
BUILD_DIR := bin
SRC_DIR := src/main/java
SOURCES := $(shell find $(SRC_DIR) -name "*.java")

.PHONY: build clean run test

build:
	mkdir -p $(BUILD_DIR)
	javac -d $(BUILD_DIR) $(SOURCES)

run: build
	java -cp $(BUILD_DIR) server.Main -c config.conf

clean:
	rm -rf $(BUILD_DIR)

test: build
	javac -d $(BUILD_DIR) -cp $(BUILD_DIR) src/test/java/http/*.java src/test/java/server/*.java
	@echo "Running Tests..."
	java -cp $(BUILD_DIR) server.RoutingIntegrationTest
	java -cp $(BUILD_DIR) server.MethodHandlingTest
	java -cp $(BUILD_DIR) server.KeepAliveIntegrationTest
