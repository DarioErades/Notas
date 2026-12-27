FROM node:22-alpine
# Chromium y fuentes para maquetar los apuntes (src/apuntes.js); las de Google Fonts las baja al vuelo
RUN apk add --no-cache chromium nss freetype harfbuzz ca-certificates ttf-freefont font-noto font-noto-emoji font-dejavu font-liberation
WORKDIR /app
COPY package*.json ./
RUN npm ci --omit=dev
COPY src ./src
COPY public ./public
ENV DATOS=/datos NODE_ENV=production CHROMIUM=/usr/bin/chromium-browser
EXPOSE 3000
CMD ["node", "src/index.js"]
