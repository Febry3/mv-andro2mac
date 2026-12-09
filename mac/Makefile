.PHONY: test build app run clean

test:
	swift test

build:
	swift build

app:
	./scripts/build-app.sh

run: app
	open build/Tray.app

clean:
	rm -rf .build build
