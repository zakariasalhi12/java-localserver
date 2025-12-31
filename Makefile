APP_NAME := java-localserver
JAR := target/$(APP_NAME)-1.0.0.jar

.PHONY: build clean run


run: clean build
	java -jar $(JAR)

build:
	mvn package

clean:
	mvn clean
