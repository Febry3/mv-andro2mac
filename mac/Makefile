.PHONY: test build app install cert run clean

test:
	swift test

build:
	swift build

cert:
	./scripts/setup-local-cert.sh

app:
	./scripts/build-app.sh

install:
	./scripts/install-app.sh

run: app
	open build/Tray.app

clean:
	rm -rf .build build
