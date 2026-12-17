FROM node:22-alpine
WORKDIR /app
COPY --chown=node:node server.mjs stats.mjs pcupdate.mjs themes.mjs package.json ./
USER node
ENV NODE_ENV=production LISTEN_HOST=0.0.0.0 DATA_DIR=/data PORT=8092
EXPOSE 8092
CMD ["node", "server.mjs"]
